package cn.jiangu.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navOptions
import androidx.navigation.toRoute
import cn.jiangu.app.ui.screens.*
import cn.jiangu.app.WatchlistBackupImportMode
import cn.jiangu.app.WatchlistBackupImportPreview
import cn.jiangu.app.WatchlistBackupImportResult
import kotlinx.serialization.Serializable

@Serializable
data object MarketRoute

@Serializable
data object ScreeningRoute

@Serializable
data object StrategyRoute

@Serializable
data object WatchlistRoute

@Serializable
data object SettingsRoute

@Serializable
data class SecurityDetailRoute(val securityId: String)

private enum class MainTab(val label: String, val icon: ImageVector) {
    Market("行情", Icons.Outlined.ShowChart),
    Screening("选股", Icons.Outlined.FilterAlt),
    Strategy("策略", Icons.Outlined.Tune),
    Watchlist("自选", Icons.Outlined.Bookmarks),
    Settings("我的", Icons.Outlined.Person)
}

@Composable
fun JianguApp(
    onExportWatchlistBackup: () -> String = { error("Backup export is not configured") },
    onPreviewWatchlistBackupImport: (String) -> WatchlistBackupImportPreview = { error("Backup import is not configured") },
    onImportWatchlistBackup: (String, WatchlistBackupImportMode) -> WatchlistBackupImportResult = { _, _ ->
        error("Backup import is not configured")
    }
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isSecurityDetail = currentDestination?.hasRoute<SecurityDetailRoute>() == true

    Scaffold(
        bottomBar = {
            if (!isSecurityDetail) {
                NavigationBar {
                    MainTab.entries.forEach { tab ->
                        val selected = when (tab) {
                            MainTab.Market -> currentDestination?.hasRoute<MarketRoute>() == true
                            MainTab.Screening -> currentDestination?.hasRoute<ScreeningRoute>() == true
                            MainTab.Strategy -> currentDestination?.hasRoute<StrategyRoute>() == true
                            MainTab.Watchlist -> currentDestination?.hasRoute<WatchlistRoute>() == true
                            MainTab.Settings -> currentDestination?.hasRoute<SettingsRoute>() == true
                        }
                        NavigationBarItem(
                            modifier = Modifier.testTag("nav_${tab.label}"),
                            selected = selected,
                            onClick = {
                                val options = navOptions {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                                when (tab) {
                                    MainTab.Market -> navController.navigate(MarketRoute, options)
                                    MainTab.Screening -> navController.navigate(ScreeningRoute, options)
                                    MainTab.Strategy -> navController.navigate(StrategyRoute, options)
                                    MainTab.Watchlist -> navController.navigate(WatchlistRoute, options)
                                    MainTab.Settings -> navController.navigate(SettingsRoute, options)
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MarketRoute,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable<MarketRoute> { MarketScreen() }
            composable<ScreeningRoute> { ScreeningScreen() }
            composable<StrategyRoute> { StrategyScreen() }
            composable<WatchlistRoute> { WatchlistScreen() }
            composable<SettingsRoute> { SettingsScreen(
                onExportWatchlistBackup = onExportWatchlistBackup,
                onPreviewWatchlistBackupImport = onPreviewWatchlistBackupImport,
                onImportWatchlistBackup = onImportWatchlistBackup
            ) }
            composable<SecurityDetailRoute> { entry ->
                val route = entry.toRoute<SecurityDetailRoute>()
                SecurityDetailScreen(
                    securityId = route.securityId,
                    onBack = navController::navigateUp
                )
            }
        }
    }
}
