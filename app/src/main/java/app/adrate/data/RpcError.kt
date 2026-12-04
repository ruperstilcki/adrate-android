package app.adrate.data

import androidx.annotation.StringRes
import app.adrate.R
import io.github.jan.supabase.exceptions.RestException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Maps server errors to messages. The SQL functions raise stable snake_case codes
 * (`raise exception 'already_rated'`), which PostgREST returns as the error message.
 */
object RpcError {
    fun code(error: Throwable): String = when (error) {
        is RestException -> error.error.trim().takeIf { it.matches(CODE) } ?: "server"
        is IOException -> "network"
        else -> "unknown"
    }

    @StringRes
    fun messageRes(code: String): Int = when (code) {
        "network" -> R.string.error_network
        "not_authenticated" -> R.string.error_not_authenticated
        "banned" -> R.string.error_banned
        "terms_required", "terms_outdated" -> R.string.error_terms_required
        "underage" -> R.string.error_underage
        "invalid_name" -> R.string.error_invalid_name
        "invalid_birth_year" -> R.string.error_invalid_birth_year
        "ad_unavailable" -> R.string.error_ad_unavailable
        "already_rated" -> R.string.error_already_rated
        "rate_limited" -> R.string.error_rate_limited
        "view_not_found", "view_abandoned", "view_expired" -> R.string.error_view_expired
        "not_watched" -> R.string.error_not_watched
        "rate_first" -> R.string.error_rate_first
        "comment_not_found" -> R.string.error_comment_not_found
        "insufficient_points" -> R.string.error_insufficient_points
        "pause_unavailable" -> R.string.error_pause_unavailable
        "pause_limit" -> R.string.error_pause_limit
        "forbidden" -> R.string.error_forbidden
        "admin_cannot_self_delete" -> R.string.error_admin_cannot_self_delete
        else -> R.string.error_generic
    }

    @StringRes
    fun messageRes(error: Throwable): Int = messageRes(code(error))

    private val CODE = Regex("[a-z_]{3,40}")
}

/** runCatching that never swallows coroutine cancellation. */
inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e)
}
