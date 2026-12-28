package cn.jiangu.app.data.watchlist

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.SyncMutation
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import cn.jiangu.app.domain.model.WatchlistValidator
import cn.jiangu.app.domain.model.WatchlistValidationResult
import cn.jiangu.app.domain.repository.PendingSyncRepository
import cn.jiangu.app.domain.repository.WatchlistRepository
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Local-first watchlist store. Entry changes and their outbox mutations are committed
 * together; callers must not write either table independently.
 */
class WatchlistDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
    }

    /**
     * Preserve the damaged database and SQLite sidecars before Android's default
     * corruption handler removes them. Recovery is deliberately explicit: never
     * replace a damaged store with an empty database or a cloud snapshot silently.
     */
    override fun onCorruption(db: SQLiteDatabase) {
        val source = File(db.path)
        val recoveryDir = File(contextFilesDir(), RECOVERY_DIRECTORY)
        val stamp = System.currentTimeMillis()
        try {
            check(recoveryDir.exists() || recoveryDir.mkdirs()) {
                "Cannot create local database recovery directory"
            }
            check(source.isFile) { "Corrupt database file is unavailable for recovery" }
            source.copyTo(File(recoveryDir, "$DATABASE_NAME.$stamp.db"), overwrite = false)
            listOf("-wal", "-shm").forEach { suffix ->
                val sidecar = File(source.path + suffix)
                if (sidecar.isFile) {
                    sidecar.copyTo(File(recoveryDir, "$DATABASE_NAME.$stamp$suffix"), overwrite = false)
                }
            }
            File(recoveryDir, "$DATABASE_NAME.$stamp.txt").writeText(
                "A local database corruption was detected. Files are quarantined for explicit recovery. " +
                    "Do not delete these files until the user has exported or recovered their data."
            )
        } catch (failure: Exception) {
            // Fail closed: retaining the original damaged database is safer than deleting it.
            throw IllegalStateException("Unable to preserve the damaged local database", failure)
        }
        super.onCorruption(db)
    }

    private fun contextFilesDir(): File = applicationContext.filesDir

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE watchlist_entries (
            id TEXT PRIMARY KEY NOT NULL, security_id TEXT NOT NULL, symbol TEXT NOT NULL,
            security_name TEXT NOT NULL, exchange_code TEXT NOT NULL, board TEXT,
            note TEXT NOT NULL, sort_order INTEGER NOT NULL, created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL, deleted_at TEXT, remote_revision INTEGER
        )""".trimIndent())
        db.execSQL("""CREATE UNIQUE INDEX index_watchlist_active_security
            ON watchlist_entries(security_id) WHERE deleted_at IS NULL""".trimIndent())
        db.execSQL("""CREATE TABLE sync_outbox (
            operation_id TEXT PRIMARY KEY NOT NULL, entry_id TEXT NOT NULL,
            operation_type TEXT NOT NULL CHECK(operation_type IN ('UPSERT','DELETE')),
            base_remote_revision INTEGER, payload TEXT NOT NULL, created_at TEXT NOT NULL,
            attempt_count INTEGER NOT NULL DEFAULT 0, last_error TEXT,
            FOREIGN KEY(entry_id) REFERENCES watchlist_entries(id)
        )""".trimIndent())
        db.execSQL("CREATE INDEX index_sync_outbox_created ON sync_outbox(created_at, operation_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("Unsupported database migration: $oldVersion -> $newVersion")
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw IllegalStateException("Database downgrade is not supported: $oldVersion -> $newVersion")
    }

    fun insertEntryAndOutbox(entry: WatchlistEntry) = inTransaction { db ->
        requireValid(entry)
        db.insertOrThrow("watchlist_entries", null, entryValues(entry))
        enqueue(db, entry, SyncOperationType.UPSERT)
    }

    /** Read, validate, transform, persist and enqueue under one write transaction. */
    fun mutateEntryAndOutbox(
        entryId: UUID,
        operation: SyncOperationType,
        transform: (WatchlistEntry) -> WatchlistEntry?
    ) = inTransaction { db ->
        val current = findById(db, entryId) ?: error("自选记录不存在")
        val updated = transform(current) ?: return@inTransaction
        require(updated.id == current.id) { "Mutation cannot change entry identity" }
        requireValid(updated)
        val changed = db.update("watchlist_entries", entryValues(updated), "id = ?", arrayOf(entryId.toString()))
        check(changed == 1) { "Watchlist entry does not exist: $entryId" }
        enqueue(db, updated, operation)
    }

    fun getActiveEntries(): List<WatchlistEntry> =
        readableDatabase.query(
            "watchlist_entries", null, "deleted_at IS NULL", null, null, null,
            "sort_order ASC, created_at ASC"
        ).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toEntry()) } }

    fun findActive(securityId: SecurityId): WatchlistEntry? =
        readableDatabase.query(
            "watchlist_entries", null, "security_id = ? AND deleted_at IS NULL",
            arrayOf(securityId.value), null, null, null, "1"
        ).use { cursor -> if (cursor.moveToFirst()) cursor.toEntry() else null }

    private fun findById(db: SQLiteDatabase, id: UUID): WatchlistEntry? =
        db.query("watchlist_entries", null, "id = ?", arrayOf(id.toString()), null, null, null, "1")
            .use { cursor -> if (cursor.moveToFirst()) cursor.toEntry() else null }

    fun pending(limit: Int): List<SyncMutation> {
        require(limit > 0) { "limit must be positive" }
        return readableDatabase.query(
            "sync_outbox", null, null, null, null, null,
            "created_at ASC, operation_id ASC", limit.toString()
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(SyncMutation(
                        operationId = UUID.fromString(cursor.getString(cursor.getColumnIndexOrThrow("operation_id"))),
                        entryId = UUID.fromString(cursor.getString(cursor.getColumnIndexOrThrow("entry_id"))),
                        operation = SyncOperationType.valueOf(cursor.getString(cursor.getColumnIndexOrThrow("operation_type"))),
                        baseRemoteRevision = cursor.nullableLong("base_remote_revision"),
                        entry = JSONObject(cursor.getString(cursor.getColumnIndexOrThrow("payload"))).toEntry(),
                        createdAt = Instant.parse(cursor.getString(cursor.getColumnIndexOrThrow("created_at")))
                    ))
                }
            }
        }
    }

    fun acknowledge(remoteRevisionsByEntry: Map<UUID, Long>, operationIds: Set<UUID>) = inTransaction { db ->
        require(remoteRevisionsByEntry.values.all { it > 0L }) { "云端版本号必须大于 0" }
        remoteRevisionsByEntry.forEach { (entryId, revision) ->
            db.execSQL(
                "UPDATE watchlist_entries SET remote_revision = MAX(COALESCE(remote_revision, 0), ?) WHERE id = ?",
                arrayOf<Any>(revision, entryId.toString())
            )
        }
        operationIds.forEach { operationId ->
            db.delete("sync_outbox", "operation_id = ?", arrayOf(operationId.toString()))
        }
    }

    fun recordFailure(operationId: UUID, message: String) = inTransaction { db ->
        db.execSQL(
            "UPDATE sync_outbox SET attempt_count = attempt_count + 1, last_error = ? WHERE operation_id = ?",
            arrayOf(message.take(2_000), operationId.toString())
        )
    }

    private fun enqueue(db: SQLiteDatabase, entry: WatchlistEntry, operation: SyncOperationType) {
        val mutation = SyncMutation(UUID.randomUUID(), entry.id, operation, entry.remoteRevision, entry, Instant.now())
        val values = ContentValues().apply {
            put("operation_id", mutation.operationId.toString())
            put("entry_id", mutation.entryId.toString())
            put("operation_type", mutation.operation.name)
            if (mutation.baseRemoteRevision == null) putNull("base_remote_revision")
            else put("base_remote_revision", mutation.baseRemoteRevision)
            put("payload", mutation.entry.toJson().toString())
            put("created_at", mutation.createdAt.toString())
        }
        db.insertOrThrow("sync_outbox", null, values)
    }

    private inline fun inTransaction(block: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun requireValid(entry: WatchlistEntry) {
        val result = WatchlistValidator.validateEntry(entry)
        require(result == WatchlistValidationResult.Valid) {
            (result as? WatchlistValidationResult.Invalid)?.reason ?: "Invalid watchlist entry"
        }
    }

    private fun entryValues(entry: WatchlistEntry) = ContentValues().apply {
        put("id", entry.id.toString())
        put("security_id", entry.security.id.value)
        put("symbol", entry.security.symbol)
        put("security_name", entry.security.name)
        put("exchange_code", entry.security.exchange.name)
        if (entry.security.board == null) putNull("board") else put("board", entry.security.board)
        put("note", entry.note)
        put("sort_order", entry.sortOrder)
        put("created_at", entry.createdAt.toString())
        put("updated_at", entry.updatedAt.toString())
        if (entry.deletedAt == null) putNull("deleted_at") else put("deleted_at", entry.deletedAt.toString())
        if (entry.remoteRevision == null) putNull("remote_revision") else put("remote_revision", entry.remoteRevision)
    }

    private fun Cursor.nullableLong(column: String): Long? {
        val index = getColumnIndexOrThrow(column)
        return if (isNull(index)) null else getLong(index)
    }

    private fun Cursor.toEntry(): WatchlistEntry {
        val boardIndex = getColumnIndexOrThrow("board")
        val deletedIndex = getColumnIndexOrThrow("deleted_at")
        return WatchlistEntry(
            id = UUID.fromString(getString(getColumnIndexOrThrow("id"))),
            security = Security(
                id = SecurityId(getString(getColumnIndexOrThrow("security_id"))),
                symbol = getString(getColumnIndexOrThrow("symbol")),
                name = getString(getColumnIndexOrThrow("security_name")),
                exchange = Exchange.valueOf(getString(getColumnIndexOrThrow("exchange_code"))),
                board = if (isNull(boardIndex)) null else getString(boardIndex)
            ),
            note = getString(getColumnIndexOrThrow("note")),
            sortOrder = getLong(getColumnIndexOrThrow("sort_order")),
            createdAt = Instant.parse(getString(getColumnIndexOrThrow("created_at"))),
            updatedAt = Instant.parse(getString(getColumnIndexOrThrow("updated_at"))),
            deletedAt = if (isNull(deletedIndex)) null else Instant.parse(getString(deletedIndex)),
            remoteRevision = nullableLong("remote_revision")
        )
    }

    private fun WatchlistEntry.toJson() = JSONObject().apply {
        put("id", id.toString())
        put("securityId", security.id.value)
        put("symbol", security.symbol)
        put("securityName", security.name)
        put("exchange", security.exchange.name)
        put("board", security.board)
        put("note", note)
        put("sortOrder", sortOrder)
        put("createdAt", createdAt.toString())
        put("updatedAt", updatedAt.toString())
        put("deletedAt", deletedAt?.toString())
        put("remoteRevision", remoteRevision)
    }

    private fun JSONObject.toEntry(): WatchlistEntry {
        val deleted = optString("deletedAt").takeIf { it.isNotEmpty() && it != "null" }
        val revision = if (isNull("remoteRevision")) null else optLong("remoteRevision")
        val board = optString("board").takeIf { it.isNotEmpty() && it != "null" }
        return WatchlistEntry(
            id = UUID.fromString(getString("id")),
            security = Security(
                id = SecurityId(getString("securityId")),
                symbol = getString("symbol"),
                name = getString("securityName"),
                exchange = Exchange.valueOf(getString("exchange")),
                board = board
            ),
            note = getString("note"),
            sortOrder = getLong("sortOrder"),
            createdAt = Instant.parse(getString("createdAt")),
            updatedAt = Instant.parse(getString("updatedAt")),
            deletedAt = deleted?.let(Instant::parse),
            remoteRevision = revision
        )
    }

    companion object {
        const val DATABASE_NAME = "jiangu-local.db"
        const val DATABASE_VERSION = 1
        private const val RECOVERY_DIRECTORY = "database-recovery"
    }
}

/** Android implementation of both durable local watchlist and outbox contracts. */
class SqliteWatchlistRepository(
    private val database: WatchlistDatabase
) : WatchlistRepository, PendingSyncRepository {
    override suspend fun listActive(): List<WatchlistEntry> = database.getActiveEntries()
    override suspend fun add(entry: WatchlistEntry) = database.insertEntryAndOutbox(entry)

    override suspend fun updateNote(entryId: UUID, note: String) {
        require(note.length <= 2_000) { "研究备注不能超过 2000 个字符" }
        database.mutateEntryAndOutbox(entryId, SyncOperationType.UPSERT) { current ->
            require(current.deletedAt == null) { "已删除的自选记录不能编辑" }
            current.copy(note = note, updatedAt = Instant.now())
        }
    }

    override suspend fun remove(entryId: UUID) {
        database.mutateEntryAndOutbox(entryId, SyncOperationType.DELETE) { current ->
            if (current.deletedAt != null) null
            else Instant.now().let { now -> current.copy(updatedAt = now, deletedAt = now) }
        }
    }

    override suspend fun restore(entryId: UUID) {
        database.mutateEntryAndOutbox(entryId, SyncOperationType.UPSERT) { current ->
            require(current.deletedAt != null) { "自选记录未删除" }
            current.copy(updatedAt = Instant.now(), deletedAt = null)
        }
    }

    override suspend fun findActiveBySecurityId(securityId: SecurityId): WatchlistEntry? =
        database.findActive(securityId)

    override suspend fun pending(limit: Int): List<SyncMutation> = database.pending(limit)
    override suspend fun acknowledge(remoteRevisionsByEntry: Map<UUID, Long>, operationIds: Set<UUID>) =
        database.acknowledge(remoteRevisionsByEntry, operationIds)
    override suspend fun recordFailure(operationId: UUID, message: String) =
        database.recordFailure(operationId, message)
}
