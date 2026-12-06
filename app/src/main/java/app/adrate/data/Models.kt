package app.adrate.data

import app.adrate.util.parseTimestampMs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DTOs for Supabase tables and RPCs (SPEC §5). Every field has an explicit @SerialName, so the
// snake_case wire names survive R8 and renames.

@Serializable
data class MyStatus(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("role") val role: String = "user",
    @SerialName("banned") val banned: Boolean = false,
    @SerialName("terms_ok") val termsOk: Boolean = false,
    @SerialName("terms_version") val termsVersion: Int = 1,
    @SerialName("balance") val balance: Long = 0,
    @SerialName("lifetime_earned") val lifetimeEarned: Long = 0,
    @SerialName("rated_today") val ratedToday: Int = 0,
    @SerialName("daily_cap") val dailyCap: Int = 0,
    @SerialName("ratings_total") val ratingsTotal: Int = 0,
    @SerialName("pause_ends_at") val pauseEndsAt: String? = null,
    @SerialName("min_app_version") val minAppVersion: Int = 0,
) {
    val isAdmin: Boolean get() = role == "admin"
    val pauseEndsAtMs: Long? get() = pauseEndsAt?.let(::parseTimestampMs)
}

@Serializable
data class AppConfig(
    @SerialName("terms_version") val termsVersion: Int = 1,
    @SerialName("daily_rating_cap") val dailyRatingCap: Int = 30,
    @SerialName("admob_enabled") val admobEnabled: Boolean = false,
    @SerialName("interstitial_every_n") val interstitialEveryN: Int = 2,
    @SerialName("interstitial_min_interval_s") val interstitialMinIntervalS: Int = 90,
    @SerialName("pause_enabled") val pauseEnabled: Boolean = false,
    @SerialName("pause_price_1h") val pausePrice1h: Int = 100,
    @SerialName("pause_price_24h") val pausePrice24h: Int = 1000,
    @SerialName("pause_max_hours") val pauseMaxHours: Int = 48,
    @SerialName("min_app_version") val minAppVersion: Int = 0,
) {
    /** Pauses are sold only while ads are actually shown (SPEC §10.3). */
    val pauseAvailable: Boolean get() = admobEnabled && pauseEnabled
}

@Serializable
data class AdminSettings(
    @SerialName("ecpm_estimate_usd") val ecpmEstimateUsd: Double = 2.0,
    @SerialName("point_value_usd") val pointValueUsd: Double = 0.001,
    @SerialName("payout_pool_percent") val payoutPoolPercent: Double = 40.0,
    @SerialName("assumed_ratings_per_hour") val assumedRatingsPerHour: Double = 20.0,
    @SerialName("pause_margin") val pauseMargin: Double = 2.0,
)

@Serializable
data class FeedAd(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String,
    @SerialName("brand") val brand: String,
    @SerialName("category") val category: String,
    @SerialName("description") val description: String? = null,
    @SerialName("thumbnail_path") val thumbnailPath: String,
    @SerialName("video_path") val videoPath: String,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("points_reward") val pointsReward: Int,
    @SerialName("pending_view_id") val pendingViewId: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class Ad(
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
    @SerialName("is_active") val isActive: Boolean,
    @SerialName("created_at") val createdAt: String,
    /** The advertiser's site, https (SPEC §5). */
    @SerialName("website_url") val websiteUrl: String? = null,
)

@Serializable
data class StartViewResult(
    @SerialName("view_id") val viewId: String,
    @SerialName("ad_id") val adId: String,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("video_path") val videoPath: String,
    @SerialName("title") val title: String,
    @SerialName("brand") val brand: String,
    @SerialName("points_reward") val pointsReward: Int,
)

@Serializable
data class CompleteViewResult(
    @SerialName("completed") val completed: Boolean,
    @SerialName("remaining_ms") val remainingMs: Long = 0,
)

@Serializable
data class SubmitRatingResult(
    @SerialName("rating_id") val ratingId: String,
    @SerialName("points_awarded") val pointsAwarded: Int,
    @SerialName("balance") val balance: Long,
    @SerialName("cap_reached") val capReached: Boolean = false,
)

@Serializable
data class MyRating(
    @SerialName("rating_id") val ratingId: String,
    @SerialName("ad_id") val adId: String,
    @SerialName("title") val title: String,
    @SerialName("brand") val brand: String,
    @SerialName("thumbnail_path") val thumbnailPath: String,
    @SerialName("stars") val stars: Int,
    @SerialName("liked") val liked: Boolean,
    @SerialName("tags") val tags: List<String> = emptyList(),
    @SerialName("reason") val reason: String? = null,
    @SerialName("points_awarded") val pointsAwarded: Int,
    @SerialName("created_at") val createdAt: String,
    @SerialName("website_url") val websiteUrl: String? = null,
)

@Serializable
data class Comment(
    @SerialName("id") val id: String,
    @SerialName("parent_id") val parentId: String? = null,
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("stars") val stars: Int? = null,
    @SerialName("liked") val liked: Boolean? = null,
    @SerialName("body") val body: String,
    @SerialName("like_count") val likeCount: Int = 0,
    @SerialName("reply_count") val replyCount: Int = 0,
    @SerialName("liked_by_me") val likedByMe: Boolean = false,
    @SerialName("is_mine") val isMine: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class AdSummary(
    @SerialName("ratings") val ratings: Int = 0,
    @SerialName("avg_stars") val avgStars: Double = 0.0,
    @SerialName("like_ratio") val likeRatio: Double = 0.0,
    @SerialName("histogram") val histogram: List<Int> = List(5) { 0 },
    @SerialName("website_url") val websiteUrl: String? = null,
)

@Serializable
data class BlockedUser(
    @SerialName("user_id") val userId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class LedgerEntry(
    @SerialName("id") val id: Long,
    @SerialName("delta") val delta: Int,
    @SerialName("reason") val reason: String,
    @SerialName("note") val note: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class ProfileDetails(
    @SerialName("birth_year") val birthYear: Int? = null,
    @SerialName("gender") val gender: String? = null,
    @SerialName("city") val city: String? = null,
)

@Serializable
data class PauseResult(
    @SerialName("ends_at") val endsAt: String,
    @SerialName("balance") val balance: Long,
)

// ---- admin ----

@Serializable
data class AdStatsRow(
    @SerialName("id") val id: String,
    @SerialName("title") val title: String,
    @SerialName("brand") val brand: String,
    @SerialName("category") val category: String,
    @SerialName("is_active") val isActive: Boolean,
    @SerialName("thumbnail_path") val thumbnailPath: String,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("points_reward") val pointsReward: Int,
    @SerialName("created_at") val createdAt: String,
    @SerialName("views_started") val viewsStarted: Int = 0,
    @SerialName("views_completed") val viewsCompleted: Int = 0,
    @SerialName("ratings") val ratings: Int = 0,
    @SerialName("avg_stars") val avgStars: Double = 0.0,
    @SerialName("like_ratio") val likeRatio: Double = 0.0,
    @SerialName("points_paid") val pointsPaid: Int = 0,
)

@Serializable
data class ViewStats(
    @SerialName("started") val started: Int = 0,
    @SerialName("completed") val completed: Int = 0,
    @SerialName("abandoned") val abandoned: Int = 0,
)

@Serializable
data class SegmentStats(
    @SerialName("ratings") val ratings: Int = 0,
    @SerialName("avg_stars") val avgStars: Double = 0.0,
)

@Serializable
data class ReasonRow(
    @SerialName("stars") val stars: Int,
    @SerialName("liked") val liked: Boolean,
    @SerialName("reason") val reason: String,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class AdDetails(
    @SerialName("summary") val summary: AdSummary = AdSummary(),
    @SerialName("views") val views: ViewStats = ViewStats(),
    /** How many users opened the website. */
    @SerialName("site_visits") val siteVisits: Int = 0,
    @SerialName("tags") val tags: Map<String, Int> = emptyMap(),
    @SerialName("age_bands") val ageBands: Map<String, SegmentStats> = emptyMap(),
    @SerialName("genders") val genders: Map<String, SegmentStats> = emptyMap(),
    @SerialName("reasons") val reasons: List<ReasonRow> = emptyList(),
)

@Serializable
data class ReportRow(
    @SerialName("comment_id") val commentId: String,
    @SerialName("ad_id") val adId: String,
    @SerialName("ad_title") val adTitle: String,
    @SerialName("body") val body: String,
    @SerialName("author_id") val authorId: String,
    @SerialName("author_name") val authorName: String,
    @SerialName("author_banned") val authorBanned: Boolean,
    @SerialName("hidden") val hidden: Boolean,
    @SerialName("open_reports") val openReports: Int,
    @SerialName("reasons") val reasons: List<String> = emptyList(),
    @SerialName("last_reported_at") val lastReportedAt: String,
)

/** Fixed lists shared with the database CHECK constraints (SPEC §5). */
object Catalog {
    val categories = listOf(
        "food", "drinks", "tech", "fashion", "beauty", "auto", "finance", "telecom", "retail", "travel",
        "entertainment", "other",
    )
    val tags = listOf("funny", "informative", "creative", "memorable", "annoying", "too_long", "boring", "confusing")
    val reportReasons = listOf("spam", "abuse", "hate", "sexual", "other")
    val genders = listOf("female", "male", "other")
    const val MAX_TAGS = 5
    const val MAX_TEXT = 1000
}
