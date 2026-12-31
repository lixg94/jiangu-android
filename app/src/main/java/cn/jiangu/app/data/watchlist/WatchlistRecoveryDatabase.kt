package cn.jiangu.app.data.watchlist

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import cn.jiangu.app.domain.model.WatchlistEntry
import java.io.File

/**
 * Isolated recovery-only staging writer. It never opens the live database and never returns
 * a SQLite handle to repositories or UI. The coordinator owns the staging filename lifecycle.
 */
internal object WatchlistRecoveryDatabase {
    data class StagedDatabase(
        val file: File,
        val entryCount: Int,
        val sha256: String
    )

    fun stage(
        context: Context,
        stagingDatabaseName: String,
        backup: ValidatedWatchlistBackup
    ): StagedDatabase {
        require(stagingDatabaseName.endsWith(".recovery-staging.db")) {
            "Recovery staging database must use the dedicated staging suffix"
        }
        require(stagingDatabaseName == File(stagingDatabaseName).name) {
            "Recovery staging database name must not contain a path"
        }
        val appContext = context.applicationContext
        val file = appContext.getDatabasePath(stagingDatabaseName)
        val sidecars = listOf(
            File("${file.path}-wal"),
            File("${file.path}-shm"),
            File("${file.path}-journal")
        )
        check(!file.exists() && sidecars.none { it.exists() }) {
            "Recovery staging path already exists; refusing to overwrite it"
        }

        val helper = StagingHelper(appContext, stagingDatabaseName)
        try {
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                backup.entries.forEach { entry ->
                    db.insertOrThrow("watchlist_entries", null, entryValues(entry))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            verifyDatabase(db, backup.entries)
        } finally {
            helper.close()
        }

        check(file.isFile) { "Recovery staging database was not created" }
        check(sidecars.none { it.exists() }) {
            "Recovery staging database retained unexpected SQLite sidecar files"
        }
        val staged = StagedDatabase(file, backup.entries.size, sha256(file))
        verifyClosedStagingDatabase(staged, backup)
        return staged
    }

    /**
     * Reopens only the closed staging file read-only and verifies its bytes, schema,
     * indexes, constraints, metadata isolation, and exact logical snapshot.
     * This deliberately has no route to the quarantined live database.
     */
    fun verifyClosedStagingDatabase(
        staged: StagedDatabase,
        backup: ValidatedWatchlistBackup
    ) {
        val file = staged.file.canonicalFile
        require(file.isFile) { "Recovery staging database is missing" }
        require(
            file.name.endsWith(".recovery-staging.db") ||
                file.name == WatchlistDatabase.DATABASE_NAME ||
                file.name.matches(Regex("promoted-[A-Za-z0-9-]+\\.db"))
        ) {
            "Recovery verifier accepts only staging or explicitly named promoted database files"
        }
        val sidecars = listOf("-wal", "-shm", "-journal").map { File(file.path + it) }
        check(sidecars.none { it.exists() }) {
            "Recovery staging database has unexpected sidecar files"
        }
        check(file.length() > 0L && sha256(file) == staged.sha256) {
            "Recovery staging database file digest mismatch"
        }
        check(staged.entryCount == backup.entries.size) {
            "Recovery staging metadata does not match validated backup"
        }

        val db = SQLiteDatabase.openDatabase(
            file.path, null, SQLiteDatabase.OPEN_READONLY
        )
        try {
            verifyDatabase(db, backup.entries)
            val requiredTables = setOf(
                "watchlist_entries", "sync_outbox", "sync_state",
                "sync_remote_conflicts", "workspace_state"
            )
            val actualTables = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table'", null
            ).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            check(actualTables.containsAll(requiredTables)) {
                "Recovery staging database is missing required schema tables"
            }
            val activeIndex = db.rawQuery(
                "PRAGMA index_list('watchlist_entries')", null
            ).use { cursor ->
                var valid = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(cursor.getColumnIndexOrThrow("name")) ==
                        "index_watchlist_active_security"
                    ) {
                        valid = cursor.getInt(cursor.getColumnIndexOrThrow("unique")) == 1 &&
                            cursor.getInt(cursor.getColumnIndexOrThrow("partial")) == 1
                    }
                }
                valid
            }
            check(activeIndex) { "Recovery staging active-security unique index is invalid" }

            val actualEntries = db.rawQuery(
                """SELECT id, security_id, symbol, security_name, exchange_code, board,
                          note, sort_order, created_at, updated_at, deleted_at, remote_revision
                   FROM watchlist_entries ORDER BY id""".trimIndent(),
                null
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(
                            listOf(
                                cursor.getString(0),
                                cursor.getString(1),
                                cursor.getString(2),
                                cursor.getString(3),
                                if (cursor.isNull(4)) null else cursor.getString(4),
                                if (cursor.isNull(5)) null else cursor.getString(5),
                                cursor.getString(6),
                                cursor.getLong(7).toString(),
                                cursor.getString(8),
                                cursor.getString(9),
                                if (cursor.isNull(10)) null else cursor.getString(10),
                                if (cursor.isNull(11)) null else cursor.getLong(11).toString()
                            )
                        )
                    }
                }
            }
            val expectedEntries = backup.entries.sortedBy { it.id.toString() }.map { entry ->
                listOf(
                    entry.id.toString(),
                    entry.security.id.value,
                    entry.security.symbol,
                    entry.security.name,
                    entry.security.exchange.name,
                    entry.security.board,
                    entry.note,
                    entry.sortOrder.toString(),
                    entry.createdAt.toString(),
                    entry.updatedAt.toString(),
                    null,
                    null
                )
            }
            check(actualEntries == expectedEntries) {
                "Recovery staging logical snapshot does not match the validated backup"
            }
        } finally {
            db.close()
        }
        check(sidecars.none { it.exists() }) {
            "Read-only recovery verification created unexpected sidecar files"
        }
        check(sha256(file) == staged.sha256) {
            "Recovery staging database changed during read-only verification"
        }
    }

    /**
     * Independently verifies the database at its official promoted path without opening the
     * normal SQLiteOpenHelper or changing the incident marker. Caller must hold the shared
     * database operation lock and ensure all ordinary helpers are closed.
     */
    fun verifyPromotedDatabase(
        context: Context,
        databaseName: String,
        expectedSha256: String,
        backup: ValidatedWatchlistBackup
    ): StagedDatabase {
        require(databaseName.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")) &&
            databaseName != "." && databaseName != ".." &&
            !databaseName.endsWith(".recovery-staging.db")) {
            "Promoted database name is invalid"
        }
        require(expectedSha256.matches(Regex("[0-9a-f]{64}"))) {
            "Promoted database digest is invalid"
        }
        val appContext = context.applicationContext
        val file = appContext.getDatabasePath(databaseName).canonicalFile
        val databaseDirectory = appContext.getDatabasePath(databaseName).parentFile?.canonicalFile
            ?: error("Database directory is missing")
        check(file.parentFile == databaseDirectory && file.isFile && file.length() > 0L) {
            "Promoted database is missing or outside the database directory"
        }
        val sidecars = listOf("-wal", "-shm", "-journal").map { File(file.path + it) }
        check(sidecars.none { it.exists() }) {
            "Promoted database has unexpected SQLite sidecar files"
        }
        check(sha256(file) == expectedSha256) {
            "Promoted database digest does not match the bound staging database"
        }
        val promoted = StagedDatabase(file, backup.entries.size, expectedSha256)
        verifyClosedStagingDatabase(promoted, backup)
        return promoted
    }

    /**
     * Reopens a published but not-yet-bound stage after process death. The orphan filename
     * is not trusted: the closed database is independently checked against the exact validated
     * backup snapshot before its digest can be persisted in the incident marker.
     */
    fun loadAndVerifyUnbound(
        context: Context,
        stagingDatabaseName: String,
        backup: ValidatedWatchlistBackup
    ): StagedDatabase {
        require(stagingDatabaseName.endsWith(".recovery-staging.db") &&
            stagingDatabaseName == File(stagingDatabaseName).name) {
            "Recovery staging database name is invalid"
        }
        val file = context.applicationContext.getDatabasePath(stagingDatabaseName).canonicalFile
        val databaseDirectory = context.applicationContext.getDatabasePath(stagingDatabaseName).parentFile?.canonicalFile
            ?: error("Recovery staging database directory is missing")
        require(file.parentFile == databaseDirectory && file.isFile && file.length() > 0L) {
            "Recovery staging database is missing or outside the database directory"
        }
        val staged = StagedDatabase(file, backup.entries.size, sha256(file))
        verifyClosedStagingDatabase(staged, backup)
        return staged
    }

    /** Reloads a marker-bound stage after process recreation and re-verifies exact contents. */
    fun loadAndVerifyBound(
        context: Context,
        guard: WatchlistDatabaseCorruptionGuard,
        backup: ValidatedWatchlistBackup,
        expectedBackupSha256: String
    ): StagedDatabase {
        require(expectedBackupSha256.matches(Regex("[0-9a-f]{64}"))) {
            "Recovery backup digest is invalid"
        }
        val binding = guard.readStagingBinding() ?: error("Recovery staging binding is missing")
        check(binding.entryCount == backup.entries.size &&
            binding.backupSha256 == expectedBackupSha256) {
            "Recovery staging binding does not match the confirmed backup"
        }
        val staged = StagedDatabase(
            context.applicationContext.getDatabasePath(binding.stagingFileName).canonicalFile,
            binding.entryCount,
            binding.databaseSha256
        )
        verifyClosedStagingDatabase(staged, backup)
        return staged
    }

    private class StagingHelper(
        context: Context,
        name: String
    ) : SQLiteOpenHelper(context, name, null, WatchlistDatabase.DATABASE_VERSION) {
        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.setForeignKeyConstraintsEnabled(true)
            val mode = db.rawQuery("PRAGMA journal_mode=DELETE", null).use { cursor ->
                check(cursor.moveToFirst()) { "Unable to set recovery journal mode" }
                cursor.getString(0)
            }
            check(mode.equals("delete", ignoreCase = true)) {
                "Recovery staging database must use DELETE journal mode"
            }
        }

        override fun onCreate(db: SQLiteDatabase) {
            WatchlistDatabaseSchema.createCurrentSchema(db)
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            error("A new recovery staging database cannot be upgraded")
        }

        override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            error("Recovery staging database downgrade is not supported")
        }
    }

    private fun verifyDatabase(db: SQLiteDatabase, entries: List<WatchlistEntry>) {
        val integrity = db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
            check(cursor.moveToFirst()) { "SQLite integrity check returned no result" }
            cursor.getString(0)
        }
        check(integrity.equals("ok", ignoreCase = true)) { "Recovery staging database failed integrity_check" }

        val foreignKeyViolation = db.rawQuery("PRAGMA foreign_key_check", null).use { it.moveToFirst() }
        check(!foreignKeyViolation) { "Recovery staging database contains foreign-key violations" }

        val entryCount = scalarLong(db, "SELECT COUNT(*) FROM watchlist_entries")
        check(entryCount == entries.size.toLong()) { "Recovery staging entry count mismatch" }
        check(scalarLong(db, "SELECT COUNT(*) FROM sync_outbox") == 0L) {
            "Recovery staging database unexpectedly contains outbox mutations"
        }
        check(scalarLong(db, "SELECT COUNT(*) FROM sync_state") == 0L) {
            "Recovery staging database unexpectedly contains sync cursors"
        }
        check(scalarLong(db, "SELECT COUNT(*) FROM sync_remote_conflicts") == 0L) {
            "Recovery staging database unexpectedly contains remote conflicts"
        }
        val accountBound = db.rawQuery(
            "SELECT account_id FROM workspace_state WHERE singleton_id = 1", null
        ).use { cursor ->
            check(cursor.moveToFirst()) { "Recovery staging workspace row is missing" }
            !cursor.isNull(0)
        }
        check(!accountBound) { "Recovery staging workspace must remain unbound" }
        check(db.version == WatchlistDatabase.DATABASE_VERSION) {
            "Recovery staging schema version mismatch"
        }
    }

    private fun scalarLong(db: SQLiteDatabase, sql: String): Long =
        db.rawQuery(sql, null).use { cursor ->
            check(cursor.moveToFirst()) { "Scalar query returned no result" }
            cursor.getLong(0)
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
        putNull("deleted_at")
        putNull("remote_revision")
    }

    private fun sha256(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
