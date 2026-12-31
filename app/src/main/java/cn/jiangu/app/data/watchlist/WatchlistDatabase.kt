package cn.jiangu.app.data.watchlist

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.ConflictResolution
import cn.jiangu.app.domain.model.WatchlistConflict
import cn.jiangu.app.domain.repository.WatchlistConflictRepository
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.RemotePageApplyResult
import cn.jiangu.app.domain.model.RemoteWatchlistChange
import cn.jiangu.app.domain.model.SyncMutation
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import cn.jiangu.app.domain.model.WatchlistValidator
import cn.jiangu.app.domain.model.WatchlistValidationResult
import cn.jiangu.app.domain.repository.LocalWorkspaceAccountRepository
import cn.jiangu.app.domain.repository.PendingSyncRepository
import cn.jiangu.app.domain.repository.SyncCursorRepository
import cn.jiangu.app.domain.repository.WatchlistRepository
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

/**
 * Local-first watchlist store. Entry changes and their outbox mutations are committed
 * together; callers must not write either table independently.
 */
enum class BackupImportMode { REPLACE, MERGE }

data class BackupImportPreview(
    val totalEntries: Int,
    val newEntries: Int,
    val duplicateSecurities: Int,
    val currentEntries: Int
)

data class BackupImportResult(
    val importedEntries: Int,
    val skippedExistingSecurities: Int,
    val mode: BackupImportMode
)

class WatchlistDatabase private constructor(
    context: Context,
    internal val corruptionGuard: WatchlistDatabaseCorruptionGuard
) : SQLiteOpenHelper(
    context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION, corruptionGuard
) {
    constructor(context: Context) : this(
        context.applicationContext,
        WatchlistDatabaseCorruptionGuard(context.applicationContext, DATABASE_NAME)
    )

    override fun getWritableDatabase(): SQLiteDatabase {
        corruptionGuard.assertAvailable()
        val opened = super.getWritableDatabase()
        if (corruptionGuard.isQuarantined()) {
            super.close()
            corruptionGuard.assertAvailable()
        }
        return opened
    }

    override fun getReadableDatabase(): SQLiteDatabase {
        corruptionGuard.assertAvailable()
        val opened = super.getReadableDatabase()
        if (corruptionGuard.isQuarantined()) {
            super.close()
            corruptionGuard.assertAvailable()
        }
        return opened
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
        db.enableWriteAheadLogging()
        corruptionGuard.assertAvailable()
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        corruptionGuard.assertAvailable()
    }

    override fun onCreate(db: SQLiteDatabase) {
        corruptionGuard.assertAvailable()
        WatchlistDatabaseSchema.createCurrentSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        corruptionGuard.assertAvailable()
        if (newVersion != DATABASE_VERSION) {
            throw IllegalStateException("Unsupported database migration: $oldVersion -> $newVersion")
        }
        if (oldVersion < 2) createSyncStateTable(db)
        if (oldVersion < 3) createRemoteConflictTable(db)
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE sync_outbox ADD COLUMN account_id TEXT")
            createWorkspaceStateTable(db)
            createOutboxAccountIndex(db)
            db.execSQL("""CREATE UNIQUE INDEX IF NOT EXISTS index_watchlist_active_security
                ON watchlist_entries(security_id) WHERE deleted_at IS NULL""".trimIndent())
        }
    }

    private fun createRemoteConflictTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS sync_remote_conflicts (
            account_id TEXT NOT NULL,
            entry_id TEXT NOT NULL,
            remote_revision INTEGER NOT NULL CHECK(remote_revision > 0),
            change_id INTEGER NOT NULL CHECK(change_id > 0),
            remote_entry_json TEXT NOT NULL,
            received_at TEXT NOT NULL,
            PRIMARY KEY(account_id, entry_id, remote_revision)
        )""".trimIndent())
        db.execSQL("""CREATE INDEX IF NOT EXISTS index_sync_remote_conflicts_account
            ON sync_remote_conflicts(account_id, change_id)""".trimIndent())
    }

    private fun createOutboxAccountIndex(db: SQLiteDatabase) {
        db.execSQL("""CREATE INDEX IF NOT EXISTS index_sync_outbox_account_created
            ON sync_outbox(account_id, created_at, operation_id)""".trimIndent())
    }

    private fun createWorkspaceStateTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS workspace_state (
            singleton_id INTEGER PRIMARY KEY NOT NULL CHECK(singleton_id = 1),
            account_id TEXT
        )""".trimIndent())
        db.execSQL("INSERT OR IGNORE INTO workspace_state(singleton_id, account_id) VALUES(1, NULL)")
    }

    /** Current immutable cloud-account binding; null means this local workspace is unbound. */
    fun getWorkspaceAccountId(): UUID? =
        readableDatabase.query(
            "workspace_state", arrayOf("account_id"), "singleton_id = 1",
            null, null, null, null, "1"
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else UUID.fromString(cursor.getString(0))
        }

    /**
     * Binds this device-local workspace to one cloud account. Existing local data is never
     * silently adopted: the caller must pass explicit confirmation before assigning its
     * unclaimed outbox mutations to the authenticated account.
     */
    fun claimWorkspace(accountId: UUID, confirmedLocalDataAdoption: Boolean) = inTransaction { db ->
        createWorkspaceStateTable(db)
        val current = db.query(
            "workspace_state", arrayOf("account_id"), "singleton_id = 1",
            null, null, null, null, "1"
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else UUID.fromString(cursor.getString(0))
        }
        if (current != null) {
            check(current == accountId) { "This local workspace is already bound to another cloud account" }
            return@inTransaction
        }

        val hasUnexpectedOwnedMutations = db.rawQuery(
            "SELECT EXISTS(SELECT 1 FROM sync_outbox WHERE account_id IS NOT NULL)", null
        ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 1 }
        check(!hasUnexpectedOwnedMutations) {
            "Unbound workspace contains already-accounted outbox rows; refusing ambiguous adoption"
        }
        val hasLocalEntries = db.rawQuery(
            "SELECT EXISTS(SELECT 1 FROM watchlist_entries)", null
        ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 1 }
        require(!hasLocalEntries || confirmedLocalDataAdoption) {
            "Explicit confirmation is required before linking existing local data to a cloud account"
        }

        val updated = db.update(
            "workspace_state",
            ContentValues().apply { put("account_id", accountId.toString()) },
            "singleton_id = 1 AND account_id IS NULL",
            null
        )
        check(updated == 1) { "Workspace account binding changed concurrently" }
        db.execSQL(
            "UPDATE sync_outbox SET account_id = ? WHERE account_id IS NULL",
            arrayOf(accountId.toString())
        )
    }

    private fun requireWorkspaceAccount(db: SQLiteDatabase, accountId: UUID) {
        val bound = db.query(
            "workspace_state", arrayOf("account_id"), "singleton_id = 1",
            null, null, null, null, "1"
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getString(0)
        }
        check(bound == accountId.toString()) {
            if (bound == null) "Local workspace is not linked to a cloud account"
            else "Authenticated account does not match this local workspace"
        }
    }

    private fun createSyncStateTable(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS sync_state (
            state_key TEXT PRIMARY KEY NOT NULL,
            long_value INTEGER NOT NULL CHECK(long_value >= 0)
        )""".trimIndent())
    }

    fun getPullCursor(accountId: UUID): Long {
        requireWorkspaceAccount(readableDatabase, accountId)
        return readPullCursor(readableDatabase, accountId)
    }

    /**
     * Applies remote snapshots, records conflicts for locally dirty entries, and advances
     * the account cursor in one SQLite transaction. No partial page can become visible.
     */
    fun applyRemotePage(
        accountId: UUID,
        expectedCursor: Long,
        newCursor: Long,
        changes: List<RemoteWatchlistChange>
    ): RemotePageApplyResult {
        require(expectedCursor >= 0L) { "expected cursor cannot be negative" }
        require(newCursor >= expectedCursor) { "new cursor cannot move backwards" }
        var previousChangeId = expectedCursor
        changes.forEach { change ->
            require(change.changeId > previousChangeId) { "remote changes must be strictly ordered" }
            require(change.changeId <= newCursor) { "remote change exceeds page cursor" }
            require(change.entryId == change.entry.id) { "remote entry identity mismatch" }
            require(change.revision > 0L && change.entry.remoteRevision == change.revision) {
                "remote revision must match the entry snapshot"
            }
            requireValid(change.entry)
            previousChangeId = change.changeId
        }
        if (changes.isEmpty()) {
            require(newCursor == expectedCursor) { "an empty page cannot advance the cursor" }
        } else {
            require(newCursor == changes.last().changeId) {
                "page cursor must equal the final change ID"
            }
        }

        return inTransaction { db ->
            requireWorkspaceAccount(db, accountId)
            val currentCursor = readPullCursor(db, accountId)
            if (currentCursor != expectedCursor) {
                return@inTransaction RemotePageApplyResult(
                    cursorMatched = false,
                    appliedCount = 0,
                    conflictCount = 0,
                    ignoredCount = 0,
                    cursor = currentCursor
                )
            }

            var applied = 0
            var conflicts = 0
            var ignored = 0
            changes.forEach { change ->
                val local = findById(db, change.entryId)
                val localRevision = local?.remoteRevision ?: 0L
                if (change.revision <= localRevision) {
                    ignored++
                    return@forEach
                }

                val hasPendingLocalMutation = db.rawQuery(
                    "SELECT EXISTS(SELECT 1 FROM sync_outbox WHERE entry_id = ? AND account_id = ?)",
                    arrayOf(change.entryId.toString(), accountId.toString())
                ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 1 }

                if (hasPendingLocalMutation) {
                    val values = ContentValues().apply {
                        put("account_id", accountId.toString())
                        put("entry_id", change.entryId.toString())
                        put("remote_revision", change.revision)
                        put("change_id", change.changeId)
                        put("remote_entry_json", change.entry.toJson().toString())
                        put("received_at", Instant.now().toString())
                    }
                    val inserted = db.insertWithOnConflict(
                        "sync_remote_conflicts", null, values, SQLiteDatabase.CONFLICT_IGNORE
                    )
                    if (inserted == -1L) ignored++ else conflicts++
                } else {
                    if (local == null) {
                        db.insertOrThrow("watchlist_entries", null, entryValues(change.entry))
                    } else {
                        val updated = db.update(
                            "watchlist_entries", entryValues(change.entry),
                            "id = ?", arrayOf(change.entryId.toString())
                        )
                        check(updated == 1) { "Remote watchlist entry disappeared during apply" }
                    }
                    applied++
                }
            }

            if (newCursor > expectedCursor) {
                val key = "watchlist_pull_cursor:$accountId"
                val initial = ContentValues().apply {
                    put("state_key", key)
                    put("long_value", 0L)
                }
                db.insertWithOnConflict("sync_state", null, initial, SQLiteDatabase.CONFLICT_IGNORE)
                val update = ContentValues().apply { put("long_value", newCursor) }
                val advanced = db.update(
                    "sync_state", update,
                    "state_key = ? AND long_value = ?",
                    arrayOf(key, expectedCursor.toString())
                )
                check(advanced == 1) { "Pull cursor changed during remote page transaction" }
            }

            RemotePageApplyResult(
                cursorMatched = true,
                appliedCount = applied,
                conflictCount = conflicts,
                ignoredCount = ignored,
                cursor = newCursor
            )
        }
    }

    /** Returns only the newest unresolved remote snapshot for each dirty entry. */
    fun getConflicts(accountId: UUID): List<WatchlistConflict> {
        val db = readableDatabase
        requireWorkspaceAccount(db, accountId)
        return db.rawQuery(
            """SELECT c.entry_id, c.remote_revision AS conflict_remote_revision, c.change_id,
                      c.remote_entry_json, c.received_at, e.*
               FROM sync_remote_conflicts AS c
               JOIN watchlist_entries AS e ON e.id = c.entry_id
               JOIN (
                   SELECT entry_id, MAX(remote_revision) AS latest_revision
                   FROM sync_remote_conflicts
                   WHERE account_id = ?
                   GROUP BY entry_id
               ) AS latest
                 ON latest.entry_id = c.entry_id
                AND latest.latest_revision = c.remote_revision
               WHERE c.account_id = ?
               ORDER BY c.change_id ASC""".trimIndent(),
            arrayOf(accountId.toString(), accountId.toString())
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val entryId = UUID.fromString(cursor.getString(cursor.getColumnIndexOrThrow("entry_id")))
                    val revision = cursor.getLong(cursor.getColumnIndexOrThrow("conflict_remote_revision"))
                    add(WatchlistConflict(
                        accountId = accountId,
                        entryId = entryId,
                        localEntry = cursor.toEntry(),
                        remoteEntry = JSONObject(cursor.getString(cursor.getColumnIndexOrThrow("remote_entry_json"))).toEntry(),
                        remoteRevision = revision,
                        changeId = cursor.getLong(cursor.getColumnIndexOrThrow("change_id")),
                        receivedAt = Instant.parse(cursor.getString(cursor.getColumnIndexOrThrow("received_at")))
                    ))
                }
            }
        }
    }

    /**
     * Resolves the latest conflict in one transaction. The local timestamp is a compare-and-set
     * guard against applying a decision made from a stale screen.
     */
    fun resolveConflict(
        accountId: UUID,
        entryId: UUID,
        remoteRevision: Long,
        expectedLocalUpdatedAt: Instant,
        resolution: ConflictResolution
    ) = inTransaction { db ->
        requireWorkspaceAccount(db, accountId)
        val local = findById(db, entryId) ?: error("冲突对应的本地自选记录已不存在")
        check(local.updatedAt == expectedLocalUpdatedAt) {
            "Local watchlist entry changed after the conflict was displayed; refresh before resolving"
        }

        val latestRevision = db.rawQuery(
            """SELECT MAX(remote_revision) FROM sync_remote_conflicts
               WHERE account_id = ? AND entry_id = ?""".trimIndent(),
            arrayOf(accountId.toString(), entryId.toString())
        ).use { cursor ->
            check(cursor.moveToFirst() && !cursor.isNull(0)) { "Conflict snapshot no longer exists" }
            cursor.getLong(0)
        }
        check(latestRevision == remoteRevision) {
            "A newer remote conflict exists; refresh before resolving"
        }

        val remoteJson = db.query(
            "sync_remote_conflicts", arrayOf("remote_entry_json"),
            "account_id = ? AND entry_id = ? AND remote_revision = ?",
            arrayOf(accountId.toString(), entryId.toString(), remoteRevision.toString()),
            null, null, null, "1"
        ).use { cursor ->
            check(cursor.moveToFirst()) { "Conflict snapshot no longer exists" }
            cursor.getString(0)
        }
        val remoteEntry = JSONObject(remoteJson).toEntry()
        check(remoteEntry.id == entryId && remoteEntry.remoteRevision == remoteRevision) {
            "Stored conflict snapshot identity or revision is invalid"
        }

        when (resolution) {
            ConflictResolution.KEEP_LOCAL -> {
                val rebasedLocal = local.copy(remoteRevision = remoteRevision)
                val updated = db.update(
                    "watchlist_entries", entryValues(rebasedLocal),
                    "id = ?", arrayOf(entryId.toString())
                )
                check(updated == 1) { "Local watchlist entry disappeared during conflict resolution" }

                // Preserve each queued content snapshot while moving its baseline to the
                // accepted server revision. The oldest mutation remains the only sendable one.
                val pendingPayloads = db.query(
                    "sync_outbox", arrayOf("operation_id", "payload"),
                    "entry_id = ? AND account_id = ?",
                    arrayOf(entryId.toString(), accountId.toString()),
                    null, null, "rowid ASC"
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(cursor.getString(0) to cursor.getString(1))
                        }
                    }
                }
                pendingPayloads.forEach { (operationId, payload) ->
                    val rebasedPayload = JSONObject(payload).put("remoteRevision", remoteRevision).toString()
                    val changed = ContentValues().apply {
                        put("base_remote_revision", remoteRevision)
                        put("payload", rebasedPayload)
                    }
                    db.update(
                        "sync_outbox", changed,
                        "operation_id = ? AND account_id = ?",
                        arrayOf(operationId, accountId.toString())
                    )
                }
            }
            ConflictResolution.ACCEPT_REMOTE -> {
                val updated = db.update(
                    "watchlist_entries", entryValues(remoteEntry),
                    "id = ?", arrayOf(entryId.toString())
                )
                check(updated == 1) { "Local watchlist entry disappeared during conflict resolution" }
                db.delete(
                    "sync_outbox", "entry_id = ? AND account_id = ?",
                    arrayOf(entryId.toString(), accountId.toString())
                )
            }
        }

        db.delete(
            "sync_remote_conflicts", "account_id = ? AND entry_id = ?",
            arrayOf(accountId.toString(), entryId.toString())
        )
        Unit
    }

    private fun readPullCursor(db: SQLiteDatabase, accountId: UUID): Long {
        val key = "watchlist_pull_cursor:$accountId"
        return db.query(
            "sync_state", arrayOf("long_value"), "state_key = ?",
            arrayOf(key), null, null, null, "1"
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else 0L }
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

    /**
     * Exports only user-owned active watchlist fields. Account bindings, sync outbox,
     * remote revisions, cursors and conflict state are deliberately excluded.
     */
    fun exportBackupJson(): String {
        val db = readableDatabase
        db.beginTransaction()
        try {
            val entries = JSONArray()
            getActiveEntries().forEach { entry ->
                entries.put(JSONObject().apply {
                    put("id", entry.id.toString())
                    put("securityId", entry.security.id.value)
                    put("symbol", entry.security.symbol)
                    put("securityName", entry.security.name)
                    put("exchange", entry.security.exchange.name)
                    put("board", entry.security.board)
                    put("note", entry.note)
                    put("sortOrder", entry.sortOrder)
                    put("createdAt", entry.createdAt.toString())
                    put("updatedAt", entry.updatedAt.toString())
                })
            }
            val backup = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("formatVersion", BACKUP_FORMAT_VERSION)
                put("createdAt", Instant.now().toString())
                put("entries", entries)
            }.toString(2)
            db.setTransactionSuccessful()
            return backup
        } finally {
            db.endTransaction()
        }
    }
    /**
     * Fully parses and validates a portable backup without writing to SQLite.
     * Imports are deliberately unavailable while cloud ownership or queued sync work
     * exists; this prevents portable data from creating cross-account mutations.
     */
    fun previewBackupImport(json: String): BackupImportPreview {
        val entries = parseBackupEntries(json)
        val db = readableDatabase
        requireUnboundWorkspace(db)
        val current = getActiveEntries()
        val currentBySecurity = current.associateBy { it.security.id.value }
        val duplicateCount = entries.count { it.security.id.value in currentBySecurity }
        return BackupImportPreview(
            totalEntries = entries.size,
            newEntries = entries.size - duplicateCount,
            duplicateSecurities = duplicateCount,
            currentEntries = current.size
        )
    }

    /**
     * Revalidates the complete backup and applies it in one SQLite transaction.
     * No outbox rows are manufactured: import is a local data recovery operation,
     * not an implicit cloud-sync command.
     */
    fun importBackup(json: String, mode: BackupImportMode): BackupImportResult {
        // Parse and validate the complete document before opening a write transaction.
        val entries = parseBackupEntries(json)
        return inTransaction { db ->
            requireUnboundWorkspace(db)
            val existing = db.query(
                "watchlist_entries", arrayOf("id", "security_id"), "deleted_at IS NULL",
                null, null, null, null
            ).use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) put(cursor.getString(1), cursor.getString(0))
                }
            }
            val allIds = db.rawQuery("SELECT id FROM watchlist_entries", null).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            if (mode == BackupImportMode.MERGE) {
                entries.forEach { entry ->
                    val sameId = entry.id.toString() in allIds
                    val sameSecurity = entry.security.id.value in existing
                    require(!sameId || sameSecurity && existing[entry.security.id.value] == entry.id.toString()) {
                        "备份中的记录 ID 与本地其他记录冲突"
                    }
                }
            }

            if (mode == BackupImportMode.REPLACE) {
                // Remove stale local-only mutations before replacing their referenced rows.
                db.delete("sync_outbox", null, null)
                db.delete("watchlist_entries", null, null)
                entries.forEach { entry ->
                    requireValid(entry)
                    db.insertOrThrow("watchlist_entries", null, entryValues(entry))
                }
                BackupImportResult(entries.size, 0, mode)
            } else {
                var imported = 0
                var skipped = 0
                entries.forEach { entry ->
                    if (entry.security.id.value in existing) {
                        skipped++
                    } else {
                        requireValid(entry)
                        db.insertOrThrow("watchlist_entries", null, entryValues(entry))
                        imported++
                    }
                }
                BackupImportResult(imported, skipped, mode)
            }
            }
    }

    private fun requireUnboundWorkspace(db: SQLiteDatabase) {
        val accountId = getWorkspaceAccountIdForWrite(db)
        check(accountId == null) {
            "当前工作区已绑定云账号。为避免跨账号同步副作用，请先解除云同步后再导入。"
        }
    }

    private fun parseBackupEntries(json: String): List<WatchlistEntry> =
        WatchlistBackupCodec.parse(json).entries

    fun findActive(securityId: SecurityId): WatchlistEntry? =
        readableDatabase.query(
            "watchlist_entries", null, "security_id = ? AND deleted_at IS NULL",
            arrayOf(securityId.value), null, null, null, "1"
        ).use { cursor -> if (cursor.moveToFirst()) cursor.toEntry() else null }

    private fun findById(db: SQLiteDatabase, id: UUID): WatchlistEntry? =
        db.query("watchlist_entries", null, "id = ?", arrayOf(id.toString()), null, null, null, "1")
            .use { cursor -> if (cursor.moveToFirst()) cursor.toEntry() else null }

    fun pending(accountId: UUID, limit: Int): List<SyncMutation> {
        require(limit > 0) { "limit must be positive" }
        requireWorkspaceAccount(readableDatabase, accountId)
        return readableDatabase.rawQuery(
            """SELECT current.* FROM sync_outbox AS current
               WHERE current.account_id = ?
                 AND NOT EXISTS (
                   SELECT 1 FROM sync_outbox AS earlier
                   WHERE earlier.entry_id = current.entry_id
                     AND earlier.account_id = current.account_id
                     AND earlier.rowid < current.rowid
               )
               ORDER BY current.rowid ASC
               LIMIT ?""".trimIndent(),
            arrayOf(accountId.toString(), limit.toString())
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

    fun acknowledge(accountId: UUID, remoteRevisionByOperation: Map<UUID, Long>) = inTransaction { db ->
        requireWorkspaceAccount(db, accountId)
        require(remoteRevisionByOperation.values.all { it > 0L }) { "云端版本号必须大于 0" }
        remoteRevisionByOperation.forEach { (operationId, revision) ->
            val entryId = db.query(
                "sync_outbox", arrayOf("entry_id", "account_id"), "operation_id = ?",
                arrayOf(operationId.toString()), null, null, null, "1"
            ).use { cursor ->
                if (!cursor.moveToFirst()) null
                else {
                    check(cursor.getString(1) == accountId.toString()) {
                        "Cannot acknowledge a mutation owned by another cloud account"
                    }
                    cursor.getString(0)
                }
            } ?: return@forEach

            // Acknowledgement must follow the per-entry outbox order. A caller
            // cannot skip an older mutation and advance a successor's base revision.
            val hasEarlierMutation = db.rawQuery(
                """SELECT EXISTS(
                    SELECT 1
                    FROM sync_outbox AS current
                    JOIN sync_outbox AS earlier
                      ON earlier.entry_id = current.entry_id
                     AND earlier.account_id = current.account_id
                     AND earlier.rowid < current.rowid
                    WHERE current.operation_id = ? AND current.account_id = ?
                )""".trimIndent(),
                arrayOf(operationId.toString(), accountId.toString())
            ).use { cursor -> cursor.moveToFirst() && cursor.getInt(0) == 1 }
            check(!hasEarlierMutation) {
                "Cannot acknowledge a watchlist mutation before its predecessors"
            }

            db.execSQL(
                """UPDATE watchlist_entries
                   SET remote_revision = MAX(COALESCE(remote_revision, 0), ?)
                   WHERE id = ?""".trimIndent(),
                arrayOf<Any>(revision, entryId.toString())
            )
            db.delete(
                "sync_outbox", "operation_id = ? AND account_id = ?",
                arrayOf(operationId.toString(), accountId.toString())
            )
            // The worker only exposes the oldest mutation per entry. Once it is
            // accepted, advance every queued successor to the returned server revision.
            db.execSQL(
                "UPDATE sync_outbox SET base_remote_revision = ? WHERE entry_id = ? AND account_id = ?",
                arrayOf<Any>(revision, entryId.toString(), accountId.toString())
            )
        }
    }

    fun recordFailure(accountId: UUID, operationId: UUID, message: String) = inTransaction { db ->
        requireWorkspaceAccount(db, accountId)
        val ownership = db.query(
            "sync_outbox", arrayOf("account_id"), "operation_id = ?",
            arrayOf(operationId.toString()), null, null, null, "1"
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else Pair(true, if (cursor.isNull(0)) null else cursor.getString(0))
        }
        if (ownership != null) {
            check(ownership.second == accountId.toString()) {
                "Cannot record failure for a mutation not owned by this cloud account"
            }
            db.execSQL(
                "UPDATE sync_outbox SET attempt_count = attempt_count + 1, last_error = ? WHERE operation_id = ? AND account_id = ?",
                arrayOf(message.take(2_000), operationId.toString(), accountId.toString())
            )
        }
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
            val boundAccount = getWorkspaceAccountIdForWrite(db)
            if (boundAccount == null) putNull("account_id") else put("account_id", boundAccount)
        }
        db.insertOrThrow("sync_outbox", null, values)
    }

    private fun getWorkspaceAccountIdForWrite(db: SQLiteDatabase): String? =
        db.query(
            "workspace_state", arrayOf("account_id"), "singleton_id = 1",
            null, null, null, null, "1"
        ).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getString(0)
        }

    private inline fun <T> inTransaction(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val result = block(db)
            db.setTransactionSuccessful()
            return result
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
        /** Shared process-wide gate for normal helper lifetimes and recovery file transitions. */
        internal fun <T> withExclusiveOperation(block: () -> T): T =
            WatchlistDatabaseOperationLock.withLock(block)

        /** Reads the durable incident marker without opening SQLite. */
        fun readCorruptionIncidentStatus(context: Context): WatchlistCorruptionIncidentStatus? =
            WatchlistDatabaseCorruptionGuard(
                context.applicationContext,
                DATABASE_NAME
            ).readIncidentStatus()

        /** Verifies preserved incident files without opening SQLite. */
        fun verifyCorruptionIncidentCopy(context: Context): WatchlistIncidentVerificationResult =
            WatchlistDatabaseCorruptionGuard(
                context.applicationContext,
                DATABASE_NAME
            ).verifyIncidentCopy()

        /** Pure recovery preflight: parse and hash the selected bytes without opening SQLite. */
        fun previewCorruptionRecovery(context: Context, json: String): Triple<String, Int, String> {
            WatchlistRecoveryBackupPreviewer.create(json).let { preview ->
                return Triple(preview.createdAt, preview.entryCount, preview.contentSha256)
            }
        }

        /**
         * Recovery orchestration stays inside the data boundary. The caller must invoke this only
         * after presenting the preview and receiving explicit user confirmation.
         */
        fun recoverCorruptionFromBackup(
            context: Context,
            confirmedJson: String,
            expectedBackupSha256: String
        ): String = withExclusiveOperation {
            val appContext = context.applicationContext
            val preview = WatchlistRecoveryBackupPreviewer.create(confirmedJson)
            check(preview.contentSha256 == expectedBackupSha256) {
                "recovery_backup_changed_after_preview"
            }
            val backup = WatchlistRecoveryBackupPreviewer.validateUnchanged(preview, confirmedJson)
            val guard = WatchlistDatabaseCorruptionGuard(appContext, DATABASE_NAME)
            val incident = guard.readIncidentStatus()
                ?: error("corruption_incident_marker_missing")
            val incidentId = incident.incidentId
                ?: error("corruption_incident_id_unreadable")
            require(UUID.fromString(incidentId).toString() == incidentId) {
                "corruption_incident_id_invalid"
            }
            when (incident.status) {
                "preserved" -> {
                    check(guard.verifyIncidentCopy().verified) {
                        "recovery_requires_verified_incident_copy"
                    }
                    guard.transitionRecoveryStatus(incidentId, "preserved", "recovery_in_progress")
                }
                "recovery_failed" -> guard.transitionRecoveryStatus(incidentId, "recovery_failed", "recovery_in_progress")
                "recovery_in_progress" -> Unit
                "recovered" -> Unit
                else -> error("corruption_recovery_not_allowed_from_${incident.status}")
            }

            if (incident.status != "recovered") {
                val rollbackBinding = guard.readRollbackBinding()
                if (rollbackBinding == null) {
                    val rollback = runCatching {
                        WatchlistRecoveryRollbackStore.loadAndVerifyUnboundCapture(
                            appContext, DATABASE_NAME, incidentId
                        )
                    }.getOrElse {
                        WatchlistRecoveryRollbackStore.capture(appContext, DATABASE_NAME, incidentId)
                    }
                    guard.bindRollbackCopy(
                        incidentId, rollback.directory, rollback.fileCount, rollback.manifestSha256
                    )
                } else {
                    WatchlistRecoveryRollbackStore.loadAndVerifyBound(appContext, DATABASE_NAME)
                }
            }

            val stagingName = "${incidentId}.recovery-staging.db"
            val stagingBinding = guard.readStagingBinding()
            if (stagingBinding == null) {
                val staged = if (appContext.getDatabasePath(stagingName).exists()) {
                    WatchlistRecoveryDatabase.loadAndVerifyUnbound(appContext, stagingName, backup)
                } else {
                    WatchlistRecoveryDatabase.stage(appContext, stagingName, backup)
                }
                guard.bindStagingDatabase(
                    incidentId, stagingName, staged.entryCount, staged.sha256, preview.contentSha256
                )
            } else {
                check(stagingBinding.incidentId == incidentId &&
                    stagingBinding.stagingFileName == stagingName &&
                    stagingBinding.backupSha256 == preview.contentSha256) {
                    "recovery_staging_binding_does_not_match_confirmed_backup"
                }
                WatchlistRecoveryDatabase.loadAndVerifyBound(
                    appContext, guard, backup, preview.contentSha256
                )
            }

            WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery(
                appContext, DATABASE_NAME, incidentId, preview, confirmedJson
            ).databaseSha256
        }

        const val DATABASE_NAME = "jiangu-local.db"
        const val DATABASE_VERSION = 4
        const val BACKUP_FORMAT = WatchlistBackupCodec.FORMAT
        const val BACKUP_FORMAT_VERSION = WatchlistBackupCodec.FORMAT_VERSION
    }
}

/** Android implementation of both durable local watchlist and outbox contracts. */
class SqliteWatchlistRepository(
    private val database: WatchlistDatabase
) : WatchlistRepository, PendingSyncRepository, SyncCursorRepository, LocalWorkspaceAccountRepository, WatchlistConflictRepository {
    override suspend fun boundAccountId(): UUID? = database.getWorkspaceAccountId()

    override suspend fun claim(accountId: UUID, confirmedLocalDataAdoption: Boolean) =
        database.claimWorkspace(accountId, confirmedLocalDataAdoption)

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

    override suspend fun pending(accountId: UUID, limit: Int): List<SyncMutation> =
        database.pending(accountId, limit)
    override suspend fun acknowledge(accountId: UUID, remoteRevisionByOperation: Map<UUID, Long>) =
        database.acknowledge(accountId, remoteRevisionByOperation)
    override suspend fun recordFailure(accountId: UUID, operationId: UUID, message: String) =
        database.recordFailure(accountId, operationId, message)

    override suspend fun conflicts(accountId: UUID): List<WatchlistConflict> =
        database.getConflicts(accountId)

    override suspend fun resolve(
        accountId: UUID,
        entryId: UUID,
        remoteRevision: Long,
        expectedLocalUpdatedAt: Instant,
        resolution: ConflictResolution
    ) = database.resolveConflict(
        accountId, entryId, remoteRevision, expectedLocalUpdatedAt, resolution
    )

    override suspend fun pullCursor(accountId: UUID): Long =
        database.getPullCursor(accountId)

    override suspend fun applyRemotePage(
        accountId: UUID,
        expectedCursor: Long,
        newCursor: Long,
        changes: List<RemoteWatchlistChange>
    ): RemotePageApplyResult = database.applyRemotePage(
        accountId, expectedCursor, newCursor, changes
    )
}
