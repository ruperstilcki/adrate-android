package app.adrate.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Comments, likes, reports and blocks (SPEC §8). Visibility rules are enforced by RLS. */
class CommentRepository(private val client: SupabaseClient) {

    suspend fun comments(adId: String): List<Comment> =
        client.postgrest.rpc("get_comments", AdIdParam(adId)).decodeList<Comment>()

    suspend fun post(adId: String, body: String, parentId: String?): String =
        client.postgrest.rpc("post_comment", PostParams(adId, body.trim(), parentId)).decodeAs<String>()

    suspend fun delete(commentId: String) {
        client.postgrest.rpc("delete_my_comment", CommentIdParam(commentId))
    }

    suspend fun setLiked(commentId: String, liked: Boolean): Int =
        client.postgrest.rpc("set_comment_like", LikeParams(commentId, liked)).decodeAs<Int>()

    suspend fun report(commentId: String, reason: String, note: String?) {
        client.postgrest.rpc("report_comment", ReportParams(commentId, reason, note?.takeIf { it.isNotBlank() }))
    }

    suspend fun setBlocked(userId: String, blocked: Boolean) {
        client.postgrest.rpc("set_user_blocked", BlockParams(userId, blocked))
    }

    suspend fun blockedUsers(): List<BlockedUser> =
        client.postgrest.rpc("get_blocked_users").decodeList<BlockedUser>()

    @Serializable
    private data class PostParams(
        @SerialName("p_ad_id") val adId: String,
        @SerialName("p_body") val body: String,
        @SerialName("p_parent_id") val parentId: String? = null,
    )

    @Serializable
    private data class CommentIdParam(@SerialName("p_comment_id") val commentId: String)

    @Serializable
    private data class LikeParams(
        @SerialName("p_comment_id") val commentId: String,
        @SerialName("p_liked") val liked: Boolean,
    )

    @Serializable
    private data class ReportParams(
        @SerialName("p_comment_id") val commentId: String,
        @SerialName("p_reason") val reason: String,
        @SerialName("p_note") val note: String? = null,
    )

    @Serializable
    private data class BlockParams(
        @SerialName("p_user_id") val userId: String,
        @SerialName("p_blocked") val blocked: Boolean,
    )
}
