package app.adrate.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.adrate.R
import app.adrate.ui.admin.AdEditorScreen
import app.adrate.ui.admin.AdPreviewScreen
import app.adrate.ui.admin.AdStatsScreen
import app.adrate.ui.admin.AdminHomeScreen
import app.adrate.ui.admin.MonetizationScreen
import app.adrate.ui.admin.ReportsScreen
import app.adrate.ui.comments.CommentsScreen
import app.adrate.ui.feed.FeedScreen
import app.adrate.ui.history.HistoryScreen
import app.adrate.ui.profile.PointsHistoryScreen
import app.adrate.ui.profile.ProfileScreen
import app.adrate.ui.rate.RateScreen
import app.adrate.ui.settings.BlockedUsersScreen
import app.adrate.ui.settings.SettingsScreen
import app.adrate.ui.watch.WatchScreen
import kotlin.reflect.KClass

private data class Tab(val route: Any, val routeClass: KClass<*>, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(FeedRoute, FeedRoute::class, R.string.tab_ads, Icons.Filled.PlayCircle),
    Tab(HistoryRoute, HistoryRoute::class, R.string.tab_history, Icons.Filled.History),
    Tab(ProfileRoute, ProfileRoute::class, R.string.tab_profile, Icons.Filled.Person),
    Tab(SettingsRoute, SettingsRoute::class, R.string.tab_settings, Icons.Filled.Settings),
)

/** The signed-in app: four tabs, and the watch -> rate -> comments flow on top (SPEC §7). */
@Composable
fun AppNavHost(onSignedOut: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val showTabs = destination != null && tabs.any { destination.hasRoute(it.routeClass) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = destination.hasRoute(tab.routeClass),
                            onClick = { nav.navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // Each screen has its own Scaffold for the top bar; the insets used by the tab bar are consumed here.
        NavHost(nav, startDestination = FeedRoute, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable<FeedRoute> {
                FeedScreen(
                    onWatch = { nav.navigate(WatchRoute(it)) },
                    onRate = { ad, viewId -> nav.navigate(RateRoute(ad.id, viewId, ad.title, ad.brand)) },
                )
            }
            composable<HistoryRoute> {
                HistoryScreen(onOpen = { adId, title -> nav.navigate(CommentsRoute(adId, title)) })
            }
            composable<ProfileRoute> {
                ProfileScreen(onPointsHistory = { nav.navigate(PointsHistoryRoute) })
            }
            composable<SettingsRoute> {
                SettingsScreen(
                    onBlockedUsers = { nav.navigate(BlockedUsersRoute) },
                    onAdmin = { nav.navigate(AdminRoute) },
                    onReports = { nav.navigate(ReportsRoute) },
                    onMonetization = { nav.navigate(MonetizationRoute) },
                    onSignedOut = onSignedOut,
                )
            }
            composable<WatchRoute> {
                WatchScreen(
                    onBack = { nav.popBackStack() },
                    onWatched = { adId, viewId, title, brand ->
                        nav.navigate(RateRoute(adId, viewId, title, brand)) {
                            popUpTo<WatchRoute> { inclusive = true }
                        }
                    },
                )
            }
            composable<RateRoute> {
                RateScreen(
                    onBack = { nav.popBackStack() },
                    onRated = { adId, title, points ->
                        nav.navigate(CommentsRoute(adId, title, points)) {
                            popUpTo<FeedRoute>()
                        }
                    },
                )
            }
            composable<CommentsRoute> {
                CommentsScreen(
                    onBack = { nav.popBackStack() },
                    onNextAd = { next ->
                        if (next == null) {
                            nav.popBackStack(FeedRoute, inclusive = false)
                        } else {
                            nav.navigate(WatchRoute(next)) { popUpTo<FeedRoute>() }
                        }
                    },
                )
            }
            composable<PointsHistoryRoute> { PointsHistoryScreen(onBack = { nav.popBackStack() }) }
            composable<BlockedUsersRoute> { BlockedUsersScreen(onBack = { nav.popBackStack() }) }

            composable<AdminRoute> {
                AdminHomeScreen(
                    onBack = { nav.popBackStack() },
                    onNewAd = { nav.navigate(AdEditorRoute()) },
                    onOpenAd = { id, title -> nav.navigate(AdStatsRoute(id, title)) },
                    onReports = { nav.navigate(ReportsRoute) },
                    onMonetization = { nav.navigate(MonetizationRoute) },
                )
            }
            composable<AdEditorRoute> {
                AdEditorScreen(onBack = { nav.popBackStack() }, onPreview = { nav.navigate(AdPreviewRoute(it)) })
            }
            composable<AdStatsRoute> {
                AdStatsScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate(AdEditorRoute(it)) },
                    onPreview = { nav.navigate(AdPreviewRoute(it)) },
                )
            }
            composable<AdPreviewRoute> { AdPreviewScreen(onBack = { nav.popBackStack() }) }
            composable<ReportsRoute> { ReportsScreen(onBack = { nav.popBackStack() }) }
            composable<MonetizationRoute> { MonetizationScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

private fun NavHostController.navigateTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
