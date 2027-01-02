package cn.jiangu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import cn.jiangu.app.ui.JianguApp
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.core.designsystem.theme.JianguTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var appContainer: AppContainer
    private var corruptionStatus by mutableStateOf<WatchlistCorruptionStatus?>(null)
    private var watchlistEntries by mutableStateOf<List<WatchlistListItem>>(emptyList())
    private var watchlistLoading by mutableStateOf(true)
    private var watchlistLoadError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        appContainer = AppContainer(applicationContext)
        corruptionStatus = appContainer.readWatchlistCorruptionStatus()
        refreshWatchlistEntries()
        setContent {
            JianguTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    JianguApp(
                        onExportWatchlistBackup = appContainer::exportWatchlistBackup,
                        onPreviewWatchlistBackupImport = appContainer::previewWatchlistBackupImport,
                        onImportWatchlistBackup = appContainer::importWatchlistBackup,
                        watchlistEntries = watchlistEntries,
                        watchlistLoading = watchlistLoading,
                        watchlistLoadError = watchlistLoadError,
                        onRefreshWatchlist = ::refreshWatchlistEntries,
                        onWatchlistChanged = ::refreshWatchlistEntries,
                        onAddWatchlistEntry = appContainer::addWatchlistEntry,
                        onUpdateWatchlistNote = appContainer::updateWatchlistNote,
                        onRemoveWatchlistEntry = appContainer::removeWatchlistEntry,
                        onRestoreWatchlistEntry = appContainer::restoreWatchlistEntry,
                        corruptionStatus = corruptionStatus,
                        onVerifyCorruptionIncidentCopy = appContainer::verifyWatchlistCorruptionIncident,
                        onPreviewCorruptionRecovery = appContainer::previewWatchlistCorruptionRecovery,
                        onRecoverFromCorruptionBackup = appContainer::recoverWatchlistFromBackup,
                        onRecoveryFinished = {
                            corruptionStatus = appContainer.readWatchlistCorruptionStatus()
                            refreshWatchlistEntries()
                        }
                    )
                }
            }
        }
    }

    /** Refresh from SQLite on create/resume/import/recovery; never open a quarantined DB. */
    internal fun refreshWatchlistEntries() {
        if (!::appContainer.isInitialized) return
        lifecycleScope.launch {
            watchlistLoading = true
            watchlistLoadError = null
            try {
                val marker = withContext(Dispatchers.IO) { appContainer.readWatchlistCorruptionStatus() }
                corruptionStatus = marker
                watchlistEntries = if (marker == null) {
                    withContext(Dispatchers.IO) { appContainer.readWatchlistEntries() }
                } else emptyList()
            } catch (failure: Exception) {
                watchlistLoadError = "自选列表加载失败：${failure.message ?: failure.javaClass.simpleName}"
            } finally {
                watchlistLoading = false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appContainer.isInitialized) {
            corruptionStatus = appContainer.readWatchlistCorruptionStatus()
            refreshWatchlistEntries()
        }
    }
}
