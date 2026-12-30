package cn.jiangu.app

import android.content.Context
import cn.jiangu.app.data.watchlist.WatchlistDatabase

enum class WatchlistBackupImportMode { REPLACE, MERGE }

data class WatchlistBackupImportPreview(
    val totalEntries: Int,
    val newEntries: Int,
    val duplicateSecurities: Int,
    val currentEntries: Int
)

data class WatchlistBackupImportResult(
    val importedEntries: Int,
    val skippedExistingSecurities: Int
)

/**
 * Application composition root. Concrete data adapters are created here and
 * exposed to UI as narrow operations rather than leaking database types.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    fun exportWatchlistBackup(): String = withDatabase { it.exportBackupJson() }

    fun previewWatchlistBackupImport(json: String): WatchlistBackupImportPreview =
        withDatabase { database ->
            database.previewBackupImport(json).let {
                WatchlistBackupImportPreview(
                    it.totalEntries, it.newEntries, it.duplicateSecurities, it.currentEntries
                )
            }
        }

    fun importWatchlistBackup(
        json: String,
        mode: WatchlistBackupImportMode
    ): WatchlistBackupImportResult = withDatabase { database ->
        val result = database.importBackup(
            json,
            if (mode == WatchlistBackupImportMode.REPLACE) cn.jiangu.app.data.watchlist.BackupImportMode.REPLACE else cn.jiangu.app.data.watchlist.BackupImportMode.MERGE
        )
        WatchlistBackupImportResult(result.importedEntries, result.skippedExistingSecurities)
    }

    private inline fun <T> withDatabase(block: (WatchlistDatabase) -> T): T {
        val database = WatchlistDatabase(appContext)
        return try { block(database) } finally { database.close() }
    }
}
