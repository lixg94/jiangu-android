package cn.jiangu.app

import android.content.Context
import cn.jiangu.app.data.watchlist.WatchlistDatabase
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import java.time.Instant
import java.util.UUID

data class WatchlistCorruptionStatus(
    val incidentId: String?,
    val createdAt: String?,
    val status: String,
    val incidentDirectory: String?,
    val failureType: String?
)

data class WatchlistCorruptionRecoveryPreview(val createdAt: String, val entryCount: Int, val contentSha256: String)

data class WatchlistIncidentVerification(
    val verified: Boolean,
    val failureReason: String?,
    val verifiedFiles: Int
)

data class WatchlistListItem(
    val id: String,
    val securityId: String,
    val symbol: String,
    val name: String,
    val exchange: String,
    val board: String?,
    val note: String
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


    /** Pure backup validation; only primitive preview metadata crosses the data boundary. */
    fun previewWatchlistCorruptionRecovery(json: String): WatchlistCorruptionRecoveryPreview =
        WatchlistDatabase.previewCorruptionRecovery(appContext, json).let {
            WatchlistCorruptionRecoveryPreview(it.first, it.second, it.third)
        }

    /** Called only after the UI's explicit replacement confirmation. */
    fun recoverWatchlistFromBackup(preview: WatchlistCorruptionRecoveryPreview, confirmedJson: String): String =
        WatchlistDatabase.recoverCorruptionFromBackup(appContext, confirmedJson, preview.contentSha256)

    /** Returns a detached snapshot of active records; no SQLite cursor or handle escapes. */
    fun readWatchlistEntries(): List<WatchlistListItem> = withDatabase { database ->
        database.getActiveEntries().map { entry ->
            WatchlistListItem(
                id = entry.id.toString(), securityId = entry.security.id.value,
                symbol = entry.security.symbol, name = entry.security.name,
                exchange = when (entry.security.exchange.name) {
                    "SSE" -> "上交所"
                    "SZSE" -> "深交所"
                    "BSE" -> "北交所"
                    else -> entry.security.exchange.name
                },
                board = entry.security.board, note = entry.note
            )
        }
    }

    fun addWatchlistEntry(symbol: String, name: String, exchange: Exchange) = withDatabase { database ->
        val normalizedSymbol = symbol.trim()
        val normalizedName = name.trim()
        val security = Security(
            id = SecurityId("${exchange.name}:$normalizedSymbol"),
            symbol = normalizedSymbol,
            name = normalizedName,
            exchange = exchange
        )
        require(database.findActive(security.id) == null) { "该证券已在自选列表中" }
        val now = Instant.now()
        val nextOrder = (database.getActiveEntries().maxOfOrNull { it.sortOrder } ?: -1L) + 1L
        database.insertEntryAndOutbox(
            WatchlistEntry(
                id = UUID.randomUUID(),
                security = security,
                sortOrder = nextOrder,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    fun updateWatchlistNote(entryId: String, note: String) = withDatabase { database ->
        val id = UUID.fromString(entryId)
        require(note.length <= 2_000) { "研究备注不能超过 2000 个字符" }
        database.mutateEntryAndOutbox(id, SyncOperationType.UPSERT) { current ->
            require(current.deletedAt == null) { "已删除的自选记录不能编辑" }
            current.copy(note = note, updatedAt = Instant.now())
        }
    }

    fun removeWatchlistEntry(entryId: String) = withDatabase { database ->
        val id = UUID.fromString(entryId)
        database.mutateEntryAndOutbox(id, SyncOperationType.DELETE) { current ->
            if (current.deletedAt != null) null
            else Instant.now().let { now -> current.copy(updatedAt = now, deletedAt = now) }
        }
    }

    fun restoreWatchlistEntry(entryId: String) = withDatabase { database ->
        val id = UUID.fromString(entryId)
        database.mutateEntryAndOutbox(id, SyncOperationType.UPSERT) { current ->
            require(current.deletedAt != null) { "自选记录未删除" }
            current.copy(updatedAt = Instant.now(), deletedAt = null)
        }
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
