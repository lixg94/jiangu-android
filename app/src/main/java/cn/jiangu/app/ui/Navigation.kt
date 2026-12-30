package cn.jiangu.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import cn.jiangu.app.WatchlistCorruptionStatus
import cn.jiangu.app.WatchlistIncidentVerification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    },
    corruptionStatus: WatchlistCorruptionStatus? = null,
    onVerifyCorruptionIncidentCopy: () -> WatchlistIncidentVerification = {
        error("Incident verification is not configured")
    }
) {
    val scope = rememberCoroutineScope()
    var verificationInProgress by remember { mutableStateOf(false) }
    var verificationMessage by remember { mutableStateOf<String?>(null) }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isSecurityDetail = currentDestination?.hasRoute<SecurityDetailRoute>() == true

    Scaffold(
        topBar = {
            if (corruptionStatus != null) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            "本地数据已隔离，暂不可读写",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            when (corruptionStatus.status) {
                                "preserved" -> "事故文件已保存。请先验证副本，再选择备份恢复；应用不会自动重建数据库。"
                                "preservation_failed" -> "原始数据副本保存失败。请勿清除应用数据或尝试重置，当前禁止自动恢复。"
                                "preserving" -> "正在保存事故文件或上次保存未完成。请勿重置数据库。"
                                "recovery_in_progress" -> "恢复流程尚未完成。原始事故文件仍应保留，可在安全恢复流程中重试。"
                                else -> "隔离状态无法确认（${corruptionStatus.status}）。为保护数据，应用已禁止自动重建数据库。"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        corruptionStatus.createdAt?.let {
                            Text("事故时间：$it", style = MaterialTheme.typography.labelSmall)
                        }
                        if (corruptionStatus.status == "preserved") {
                            TextButton(
                                enabled = !verificationInProgress,
                                onClick = {
                                    scope.launch {
                                        verificationInProgress = true
                                        verificationMessage = "正在校验事故副本…"
                                        try {
                                            val result = withContext(Dispatchers.IO) {
                                                onVerifyCorruptionIncidentCopy()
                                            }
                                            verificationMessage = if (result.verified) {
                                                "事故副本已验证：${result.verifiedFiles} 个文件的长度与 SHA-256 校验通过。"
                                            } else {
                                                "副本验证失败：${result.failureReason ?: "原因未知"}。数据库继续保持隔离。"
                                            }
                                        } catch (failure: Exception) {
                                            verificationMessage = "副本验证失败：${failure.message ?: failure.javaClass.simpleName}。数据库继续保持隔离。"
                                        } finally {
                                            verificationInProgress = false
                                        }
                                    }
                                }
                            ) {
                                Text(if (verificationInProgress) "正在验证…" else "验证事故副本")
                            }
                        }
                        verificationMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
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
