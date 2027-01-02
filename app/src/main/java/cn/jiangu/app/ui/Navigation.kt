package cn.jiangu.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.WatchlistListItem
import cn.jiangu.app.WatchlistBackupImportPreview
import cn.jiangu.app.WatchlistBackupImportResult
import cn.jiangu.app.WatchlistCorruptionStatus
import cn.jiangu.app.WatchlistIncidentVerification
import cn.jiangu.app.WatchlistCorruptionRecoveryPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val MAX_CORRUPTION_RECOVERY_BACKUP_BYTES = 10 * 1024 * 1024


@Composable
internal fun RecoverySuccessFeedback(
    recoveryMessage: String?,
    corruptionStatus: WatchlistCorruptionStatus?,
    snackbarHostState: SnackbarHostState
) {
    LaunchedEffect(recoveryMessage, corruptionStatus) {
        val message = recoveryMessage
        if (corruptionStatus == null && message?.startsWith("恢复完成，正式数据库 SHA-256：") == true) {
            snackbarHostState.showSnackbar(message)
        }
    }
}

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
    watchlistEntries: List<WatchlistListItem> = emptyList(),
    watchlistLoading: Boolean = false,
    watchlistLoadError: String? = null,
    onRefreshWatchlist: () -> Unit = {},
    onWatchlistChanged: () -> Unit = {},
    onAddWatchlistEntry: (String, String, Exchange) -> Unit = { _, _, _ -> error("Watchlist add is not configured") },
    onUpdateWatchlistNote: (String, String) -> Unit = { _, _ -> error("Watchlist note update is not configured") },
    onRemoveWatchlistEntry: (String) -> Unit = { error("Watchlist remove is not configured") },
    onRestoreWatchlistEntry: (String) -> Unit = { error("Watchlist restore is not configured") },
    corruptionStatus: WatchlistCorruptionStatus? = null,
    onVerifyCorruptionIncidentCopy: () -> WatchlistIncidentVerification = {
        error("Incident verification is not configured")
    },
    onPreviewCorruptionRecovery: (String) -> WatchlistCorruptionRecoveryPreview = {
        error("Recovery preview is not configured")
    },
    onRecoverFromCorruptionBackup: (WatchlistCorruptionRecoveryPreview, String) -> String = { _, _ ->
        error("Recovery is not configured")
    },
    onRecoveryFinished: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val recoverySnackbarHostState = remember { SnackbarHostState() }
    var verificationInProgress by remember { mutableStateOf(false) }
    var verificationMessage by remember { mutableStateOf<String?>(null) }
    var verifiedIncidentId by remember { mutableStateOf<String?>(null) }
    val incidentCopyVerified = corruptionStatus?.incidentId != null && verifiedIncidentId == corruptionStatus.incidentId
    val context = LocalContext.current
    var recoveryInProgress by remember { mutableStateOf(false) }
    var recoveryMessage by remember { mutableStateOf<String?>(null) }
    var pendingRecoveryJson by remember { mutableStateOf<String?>(null) }
    var recoveryPreview by remember { mutableStateOf<WatchlistCorruptionRecoveryPreview?>(null) }
    var showRecoveryConfirmation by remember { mutableStateOf(false) }
    val recoveryFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                recoveryMessage = "正在读取并校验恢复备份…"
                try {
                    val json = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val output = java.io.ByteArrayOutputStream()
                            val buffer = ByteArray(8 * 1024)
                            var totalBytes = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                require(totalBytes <= MAX_CORRUPTION_RECOVERY_BACKUP_BYTES) {
                                    "备份文件不能超过 10 MB"
                                }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        } ?: error("无法读取备份文件")
                        bytes.toString(Charsets.UTF_8)
                    }
                    val preview = withContext(Dispatchers.IO) { onPreviewCorruptionRecovery(json) }
                    pendingRecoveryJson = json
                    recoveryPreview = preview
                    recoveryMessage = "备份格式与数据校验通过。尚未修改本地数据库。"
                    showRecoveryConfirmation = true
                } catch (failure: Exception) {
                    recoveryMessage = "恢复预检失败：${failure.message ?: failure.javaClass.simpleName}。数据库继续保持隔离。"
                }
            }
        }
    }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isSecurityDetail = currentDestination?.hasRoute<SecurityDetailRoute>() == true

    RecoverySuccessFeedback(recoveryMessage, corruptionStatus, recoverySnackbarHostState)

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = recoverySnackbarHostState) },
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
                                            verifiedIncidentId = if (result.verified) corruptionStatus?.incidentId else null
                                            verificationMessage = if (result.verified) {
                                                "事故副本已验证：${result.verifiedFiles} 个文件的长度与 SHA-256 校验通过。"
                                            } else {
                                                "副本验证失败：${result.failureReason ?: "原因未知"}。数据库继续保持隔离。"
                                            }
                                        } catch (failure: Exception) {
                                            verifiedIncidentId = null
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
                        if (corruptionStatus.status in setOf("recovery_failed", "recovery_in_progress") ||
                            (corruptionStatus.status == "preserved" && incidentCopyVerified)) {
                            Button(
                                enabled = !recoveryInProgress,
                                onClick = { recoveryFileLauncher.launch(arrayOf("application/json")) }
                            ) {
                                Text("选择备份并恢复数据库")
                            }
                            recoveryMessage?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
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
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedTextColor = MaterialTheme.colorScheme.primary
                            )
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
            composable<WatchlistRoute> {
                WatchlistScreen(
                    entries = watchlistEntries,
                    isLoading = watchlistLoading,
                    loadError = watchlistLoadError,
                    onRefresh = onRefreshWatchlist,
                    onAddEntry = onAddWatchlistEntry,
                    onUpdateNote = onUpdateWatchlistNote,
                    onRemoveEntry = onRemoveWatchlistEntry,
                    onRestoreEntry = onRestoreWatchlistEntry,
                    onOpenSecurity = { securityId -> navController.navigate(SecurityDetailRoute(securityId)) }
                )
            }
            composable<SettingsRoute> { SettingsScreen(
                onExportWatchlistBackup = onExportWatchlistBackup,
                onPreviewWatchlistBackupImport = onPreviewWatchlistBackupImport,
                onImportWatchlistBackup = onImportWatchlistBackup,
                onWatchlistChanged = onWatchlistChanged
            ) }
            composable<SecurityDetailRoute> { entry ->
                val route = entry.toRoute<SecurityDetailRoute>()
                SecurityDetailScreen(
                    securityId = route.securityId,
                    watchlistEntry = watchlistEntries.firstOrNull { it.securityId == route.securityId },
                    onBack = navController::navigateUp,
                    onUpdateNote = onUpdateWatchlistNote,
                    onNoteUpdated = onWatchlistChanged
                )
            }
        }
    if (showRecoveryConfirmation) {
        CorruptionRecoveryConfirmationDialog(
            preview = recoveryPreview,
            recoveryInProgress = recoveryInProgress,
            canConfirm = pendingRecoveryJson != null,
            onDismiss = {
                if (!recoveryInProgress) {
                    showRecoveryConfirmation = false
                    pendingRecoveryJson = null
                    recoveryPreview = null
                }
            },
            onConfirm = {
                val json = pendingRecoveryJson ?: return@CorruptionRecoveryConfirmationDialog
                val selectedPreview = recoveryPreview ?: return@CorruptionRecoveryConfirmationDialog
                scope.launch {
                    recoveryInProgress = true
                    recoveryMessage = "正在准备回滚副本并执行安全恢复…"
                    try {
                        val digest = withContext(Dispatchers.IO) {
                            onRecoverFromCorruptionBackup(selectedPreview, json)
                        }
                        recoveryMessage = "恢复完成，正式数据库 SHA-256：$digest"
                        pendingRecoveryJson = null
                        recoveryPreview = null
                        showRecoveryConfirmation = false
                        onRecoveryFinished()
                    } catch (failure: Exception) {
                        recoveryMessage = "恢复未完成：${failure.message ?: failure.javaClass.simpleName}。数据库仍保持隔离，可检查备份后重试。"
                    } finally {
                        recoveryInProgress = false
                    }
                }
            }
        )
    }
    }
}
