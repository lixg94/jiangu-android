package cn.jiangu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import cn.jiangu.app.ui.JianguApp
import cn.jiangu.core.designsystem.theme.JianguTheme

class MainActivity : ComponentActivity() {
    private lateinit var appContainer: AppContainer
    private var corruptionStatus by mutableStateOf<WatchlistCorruptionStatus?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appContainer = AppContainer(applicationContext)
        corruptionStatus = appContainer.readWatchlistCorruptionStatus()
        setContent {
            JianguTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    JianguApp(
                        onExportWatchlistBackup = appContainer::exportWatchlistBackup,
                        onPreviewWatchlistBackupImport = appContainer::previewWatchlistBackupImport,
                        onImportWatchlistBackup = appContainer::importWatchlistBackup,
                        corruptionStatus = corruptionStatus,
                        onVerifyCorruptionIncidentCopy = appContainer::verifyWatchlistCorruptionIncident,
                        onPreviewCorruptionRecovery = appContainer::previewWatchlistCorruptionRecovery,
                        onRecoverFromCorruptionBackup = appContainer::recoverWatchlistFromBackup,
                        onRecoveryFinished = {
                            corruptionStatus = appContainer.readWatchlistCorruptionStatus()
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appContainer.isInitialized) {
            // Marker-only read: never opens SQLite, including while the database is quarantined.
            corruptionStatus = appContainer.readWatchlistCorruptionStatus()
        }
    }
}
