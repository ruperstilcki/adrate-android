package app.adrate.data

import android.net.Uri
import app.adrate.player.VideoMetadata
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.UploadStatus
import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.storage.uploadAsFlow
import io.ktor.http.ContentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** Admin-only data (SPEC §11). The server checks the role on every call; this is just the client. */
class AdminRepository(private val client: SupabaseClient) {

    suspend fun adStats(): List<AdStatsRow> =
        client.postgrest.rpc("admin_ad_stats").decodeAs<List<AdStatsRow>>()

    suspend fun adDetails(adId: String): AdDetails =
        client.postgrest.rpc("admin_ad_details", AdIdParam(adId)).decodeAs<AdDetails>()

    suspend fun updateAd(id: String, update: AdUpdate) {
        // The client omits nulls (so SQL defaults apply to RPCs); here a null must clear the column.
        client.from("ads").update(withNulls.encodeToJsonElement(AdUpdate.serializer(), update)) {
            filter { eq("id", id) }
        }
    }

    suspend fun setActive(id: String, active: Boolean) {
        client.from("ads").update({ set("is_active", active) }) { filter { eq("id", id) } }
    }

    suspend fun reports(): List<ReportRow> =
        client.postgrest.rpc("admin_list_reports").decodeAs<List<ReportRow>>()

    suspend fun setCommentHidden(commentId: String, hidden: Boolean) {
        client.postgrest.rpc("admin_set_comment_hidden", HiddenParams(commentId, hidden))
    }

    suspend fun resolveReports(commentId: String) {
        client.postgrest.rpc("admin_resolve_reports", CommentIdParam(commentId))
    }

    suspend fun setBanned(userId: String, banned: Boolean) {
        client.postgrest.rpc("admin_set_banned", BanParams(userId, banned))
    }

    suspend fun settings(): AdminSettings =
        client.from("admin_settings").select().decodeSingle<AdminSettings>()

    suspend fun saveSettings(settings: AdminSettings) {
        client.from("admin_settings").update(settings) { filter { eq("id", 1) } }
    }

    private val withNulls = Json { explicitNulls = true; encodeDefaults = true }

    // ---- upload (SPEC §11.2) ----

    internal suspend fun uploadThumbnail(adId: String, jpeg: ByteArray): String {
        val path = "$adId/thumb.jpg"
        client.storage.from(Backend.THUMB_BUCKET).upload(path, jpeg) {
            contentType = ContentType.Image.JPEG
            upsert = true
        }
        return path
    }

    internal fun uploadVideo(adId: String, uri: Uri) =
        client.storage.from(Backend.VIDEO_BUCKET).uploadAsFlow("$adId/video.mp4", uri) {
            contentType = ContentType.Video.MP4
            upsert = true
        }

    internal suspend fun insertAd(ad: AdInsert) {
        client.from("ads").insert(ad)
    }

    internal suspend fun deleteMedia(adId: String) {
        attempt { client.storage.from(Backend.VIDEO_BUCKET).delete("$adId/video.mp4") }
        attempt { client.storage.from(Backend.THUMB_BUCKET).delete("$adId/thumb.jpg") }
    }

    @Serializable
    data class AdUpdate(
        @SerialName("title") val title: String,
        @SerialName("brand") val brand: String,
        @SerialName("description") val description: String?,
        @SerialName("category") val category: String,
        @SerialName("points_reward") val pointsReward: Int,
        @SerialName("max_rewarded_ratings") val maxRewardedRatings: Int?,
        @SerialName("website_url") val websiteUrl: String?,
        @SerialName("is_active") val isActive: Boolean,
    )

    @Serializable
    internal data class AdInsert(
        @SerialName("id") val id: String,
        @SerialName("title") val title: String,
        @SerialName("brand") val brand: String,
        @SerialName("description") val description: String? = null,
        @SerialName("category") val category: String,
        @SerialName("video_path") val videoPath: String,
        @SerialName("thumbnail_path") val thumbnailPath: String,
        @SerialName("duration_ms") val durationMs: Long,
        @SerialName("width") val width: Int? = null,
        @SerialName("height") val height: Int? = null,
        @SerialName("points_reward") val pointsReward: Int,
        @SerialName("max_rewarded_ratings") val maxRewardedRatings: Int? = null,
        @SerialName("website_url") val websiteUrl: String? = null,
        @SerialName("is_active") val isActive: Boolean = false,
    )

    @Serializable
    private data class HiddenParams(
        @SerialName("p_comment_id") val commentId: String,
        @SerialName("p_hidden") val hidden: Boolean,
    )

    @Serializable
    private data class CommentIdParam(@SerialName("p_comment_id") val commentId: String)

    @Serializable
    private data class BanParams(
        @SerialName("p_user_id") val userId: String,
        @SerialName("p_banned") val banned: Boolean,
    )
}

/**
 * Uploads a new ad (thumbnail, video, row) in the application scope, so leaving the editor does
 * not cancel it. The ad is saved inactive: the admin previews it and switches it on.
 */
class AdUploader(
    private val admin: AdminRepository,
    private val scope: CoroutineScope,
) {
    sealed interface State {
        data object Idle : State
        data class Uploading(val title: String, val progress: Float) : State
        data class Done(val adId: String, val title: String) : State
        data class Failed(val messageRes: Int) : State
    }

    data class NewAd(
        val uri: Uri,
        val metadata: VideoMetadata,
        val title: String,
        val brand: String,
        val description: String?,
        val category: String,
        val pointsReward: Int,
        val maxRewardedRatings: Int?,
        val websiteUrl: String?,
    )

    private val stateFlow = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = stateFlow
    private var job: Job? = null

    fun start(ad: NewAd) {
        if (job?.isActive == true) return
        job = scope.launch {
            val id = UUID.randomUUID().toString()
            stateFlow.value = State.Uploading(ad.title, 0f)
            val result = attempt {
                val thumbPath = admin.uploadThumbnail(id, ad.metadata.thumbnailJpeg)
                admin.uploadVideo(id, ad.uri).collect { status ->
                    if (status is UploadStatus.Progress && status.contentLength > 0) {
                        stateFlow.value = State.Uploading(ad.title, status.totalBytesSend.toFloat() / status.contentLength)
                    }
                }
                admin.insertAd(
                    AdminRepository.AdInsert(
                        id = id,
                        title = ad.title.trim(),
                        brand = ad.brand.trim(),
                        description = ad.description?.trim()?.takeIf { it.isNotEmpty() },
                        category = ad.category,
                        videoPath = "$id/video.mp4",
                        thumbnailPath = thumbPath,
                        durationMs = ad.metadata.durationMs,
                        width = ad.metadata.width,
                        height = ad.metadata.height,
                        pointsReward = ad.pointsReward,
                        maxRewardedRatings = ad.maxRewardedRatings,
                        websiteUrl = ad.websiteUrl,
                    ),
                )
            }
            stateFlow.value = result.fold(
                onSuccess = { State.Done(id, ad.title.trim()) },
                onFailure = {
                    admin.deleteMedia(id)
                    State.Failed(RpcError.messageRes(it))
                },
            )
        }
    }

    fun acknowledge() {
        if (stateFlow.value is State.Done || stateFlow.value is State.Failed) stateFlow.value = State.Idle
    }
}
