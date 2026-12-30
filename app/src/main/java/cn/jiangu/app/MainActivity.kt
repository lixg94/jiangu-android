package cn.jiangu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cn.jiangu.app.ui.JianguApp
import cn.jiangu.core.designsystem.theme.JianguTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appContainer = AppContainer(applicationContext)
        setContent {
            JianguTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) { JianguApp(
                    onExportWatchlistBackup = appContainer::exportWatchlistBackup,
                    onPreviewWatchlistBackupImport = appContainer::previewWatchlistBackupImport,
                    onImportWatchlistBackup = appContainer::importWatchlistBackup,
                    corruptionStatus = appContainer.readWatchlistCorruptionStatus(),
                    onVerifyCorruptionIncidentCopy = appContainer::verifyWatchlistCorruptionIncident
                ) }
            }
        }
    }
}
