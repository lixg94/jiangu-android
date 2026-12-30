package cn.jiangu.app

import android.content.Context
import cn.jiangu.app.data.watchlist.WatchlistDatabase
import cn.jiangu.app.data.watchlist.WatchlistDatabaseCorruptionGuard

data class WatchlistCorruptionStatus(
    val incidentId: String?,
    val createdAt: String?,
    val status: String,
    val incidentDirectory: String?,
    val failureType: String?
)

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

    /** Reads the incident marker only; it never opens the quarantined SQLite file. */
    fun readWatchlistCorruptionStatus(): WatchlistCorruptionStatus? =
        WatchlistDatabaseCorruptionGuard(appContext, WatchlistDatabase.DATABASE_NAME)
            .readIncidentStatus()
            ?.let {
                WatchlistCorruptionStatus(
                    it.incidentId, it.createdAt, it.status, it.incidentDirectory, it.failureType
                )
            }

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
