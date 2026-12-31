package cn.jiangu.app

import android.content.Context
import cn.jiangu.app.data.watchlist.WatchlistDatabase
import cn.jiangu.app.data.watchlist.WatchlistDatabaseCorruptionGuard
import cn.jiangu.app.data.watchlist.WatchlistRecoveryBackupPreview
import cn.jiangu.app.data.watchlist.WatchlistRecoveryBackupPreviewer
import cn.jiangu.app.data.watchlist.WatchlistRecoveryDatabase
import cn.jiangu.app.data.watchlist.WatchlistRecoveryPromotionCoordinator
import cn.jiangu.app.data.watchlist.WatchlistRecoveryRollbackStore
import java.util.UUID

data class WatchlistCorruptionStatus(
    val incidentId: String?,
    val createdAt: String?,
    val status: String,
    val incidentDirectory: String?,
    val failureType: String?
)

data class WatchlistIncidentVerification(
    val verified: Boolean,
    val failureReason: String?,
    val verifiedFiles: Int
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
        WatchlistDatabase.readCorruptionIncidentStatus(appContext)
            ?.let {
                WatchlistCorruptionStatus(
                    it.incidentId, it.createdAt, it.status, it.incidentDirectory, it.failureType
                )
            }

    /** Verifies only the preserved incident copy; it never opens SQLite. */
    fun verifyWatchlistCorruptionIncident(): WatchlistIncidentVerification {
        val result = WatchlistDatabase.verifyCorruptionIncidentCopy(appContext)
        return WatchlistIncidentVerification(
            result.verified, result.failureReason, result.verifiedFiles
        )
    }


    /** Pure backup validation for quarantined recovery; does not open SQLite or mutate files. */
    fun previewWatchlistCorruptionRecovery(json: String): WatchlistRecoveryBackupPreview =
        WatchlistRecoveryBackupPreviewer.create(json)

    /** Explicitly confirmed recovery entry point; all mutations occur after user confirmation. */
    fun recoverWatchlistFromBackup(
        preview: WatchlistRecoveryBackupPreview,
        confirmedJson: String
    ): String = withWatchlistRecoveryExclusive {
        val databaseName = WatchlistDatabase.DATABASE_NAME
        val guard = WatchlistDatabaseCorruptionGuard(appContext, databaseName)
        val incident = guard.readIncidentStatus()
            ?: error("本地数据库隔离标记不存在，不能执行隔离恢复")
        val incidentId = incident.incidentId
            ?: error("事故标记无法识别，数据库继续保持隔离")
        require(UUID.fromString(incidentId).toString() == incidentId) {
            "事故标记 ID 无效，数据库继续保持隔离"
        }
        when (incident.status) {
            "preserved" -> guard.transitionRecoveryStatus(incidentId, "preserved", "recovery_in_progress")
            "recovery_failed" -> guard.transitionRecoveryStatus(incidentId, "recovery_failed", "recovery_in_progress")
            "recovery_in_progress" -> Unit
            else -> error("当前隔离状态不允许恢复：${incident.status}")
        }

        val rollbackBinding = guard.readRollbackBinding()
        if (rollbackBinding == null) {
            val rollback = runCatching {
                WatchlistRecoveryRollbackStore.loadAndVerifyUnboundCapture(appContext, databaseName, incidentId)
            }.getOrElse {
                WatchlistRecoveryRollbackStore.capture(appContext, databaseName, incidentId)
            }
            guard.bindRollbackCopy(incidentId, rollback.directory, rollback.fileCount, rollback.manifestSha256)
        } else {
            WatchlistRecoveryRollbackStore.loadAndVerifyBound(appContext, databaseName)
        }

        val backup = WatchlistRecoveryBackupPreviewer.validateUnchanged(preview, confirmedJson)
        val stagingName = "${incidentId}.recovery-staging.db"
        val stagingBinding = guard.readStagingBinding()
        if (stagingBinding == null) {
            val staged = if (appContext.getDatabasePath(stagingName).exists()) {
                WatchlistRecoveryDatabase.loadAndVerifyUnbound(appContext, stagingName, backup)
            } else {
                WatchlistRecoveryDatabase.stage(appContext, stagingName, backup)
            }
            guard.bindStagingDatabase(incidentId, stagingName, staged.entryCount, staged.sha256, preview.contentSha256)
        } else {
            check(stagingBinding.incidentId == incidentId &&
                stagingBinding.stagingFileName == stagingName &&
                stagingBinding.backupSha256 == preview.contentSha256) {
                "恢复暂存数据与当前确认的备份不匹配"
            }
            WatchlistRecoveryDatabase.loadAndVerifyBound(appContext, guard, backup, preview.contentSha256)
        }

        WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery(
            appContext, databaseName, incidentId, preview, confirmedJson
        ).databaseSha256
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

    /**
     * Runs a recovery-only critical section under the same process-wide lock as every
     * ordinary database helper lifetime. The callback must not leak SQLite handles.
     */
    internal fun <T> withWatchlistRecoveryExclusive(block: () -> T): T =
        WatchlistDatabase.withExclusiveOperation(block)

    private inline fun <T> withDatabase(crossinline block: (WatchlistDatabase) -> T): T =
        WatchlistDatabase.withExclusiveOperation {
            val database = WatchlistDatabase(appContext)
            try {
                block(database)
            } finally {
                database.close()
            }
        }
}
