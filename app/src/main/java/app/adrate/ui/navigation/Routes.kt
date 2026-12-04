package app.adrate.ui.navigation

import kotlinx.serialization.Serializable

// Top-level tabs
@Serializable data object FeedRoute
@Serializable data object HistoryRoute
@Serializable data object ProfileRoute
@Serializable data object SettingsRoute

// Watch -> rate -> comments
@Serializable data class WatchRoute(val adId: String)
@Serializable data class RateRoute(val adId: String, val viewId: String, val title: String, val brand: String)
@Serializable data class CommentsRoute(val adId: String, val title: String, val justRatedPoints: Int = -1)

// Profile and settings
@Serializable data object PointsHistoryRoute
@Serializable data object BlockedUsersRoute

// Admin (SPEC §11)
@Serializable data object AdminRoute
@Serializable data class AdEditorRoute(val adId: String? = null)
@Serializable data class AdStatsRoute(val adId: String, val title: String)
@Serializable data class AdPreviewRoute(val adId: String)
@Serializable data object ReportsRoute
@Serializable data object MonetizationRoute
