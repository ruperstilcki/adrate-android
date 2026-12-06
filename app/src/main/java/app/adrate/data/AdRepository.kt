package app.adrate.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Ads to watch, watching and rating (SPEC §7). */
class AdRepository(private val client: SupabaseClient) {

    suspend fun feed(limit: Int = 50): List<FeedAd> =
        client.postgrest.rpc("get_feed", LimitParam(limit)).decodeList<FeedAd>()

    suspend fun ad(id: String): Ad =
        client.from("ads").select { filter { eq("id", id) } }.decodeSingle<Ad>()

    fun videoUrl(path: String): String = client.videoUrl(path)

    fun thumbnailUrl(path: String): String = client.thumbnailUrl(path)

    /** Starts the server clock; playback must start only after this returns. */
    suspend fun startView(adId: String): StartViewResult =
        client.postgrest.rpc("start_view", AdIdParam(adId)).decodeAs<StartViewResult>()

    suspend fun completeView(viewId: String): CompleteViewResult =
        client.postgrest.rpc("complete_view", ViewIdParam(viewId)).decodeAs<CompleteViewResult>()

    suspend fun submitRating(
        viewId: String,
        stars: Int,
        liked: Boolean,
        tags: List<String>,
        reason: String?,
        postPublicly: Boolean,
    ): SubmitRatingResult =
        client.postgrest.rpc(
            "submit_rating",
            SubmitParams(viewId, stars, liked, tags, reason?.trim()?.takeIf { it.isNotEmpty() }, postPublicly),
        ).decodeAs<SubmitRatingResult>()

    suspend fun myRatings(limit: Int = 100): List<MyRating> =
        client.postgrest.rpc("get_my_ratings", LimitParam(limit)).decodeList<MyRating>()

    suspend fun summary(adId: String): AdSummary =
        client.postgrest.rpc("ad_summary", AdIdParam(adId)).decodeAs<AdSummary>()

    /** Counts the user once per ad for the admin's statistics; no points. Only after the ad was watched. */
    suspend fun recordSiteVisit(adId: String) {
        client.postgrest.rpc("record_site_visit", AdIdParam(adId))
    }

    @Serializable
    private data class LimitParam(@SerialName("p_limit") val limit: Int)

    @Serializable
    private data class ViewIdParam(@SerialName("p_view_id") val viewId: String)

    @Serializable
    private data class SubmitParams(
        @SerialName("p_view_id") val viewId: String,
        @SerialName("p_stars") val stars: Int,
        @SerialName("p_liked") val liked: Boolean,
        @SerialName("p_tags") val tags: List<String>,
        @SerialName("p_reason") val reason: String? = null,
        @SerialName("p_post_publicly") val postPublicly: Boolean,
    )
}

@Serializable
internal data class AdIdParam(@SerialName("p_ad_id") val adId: String)
