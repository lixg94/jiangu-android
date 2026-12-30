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
        return StagedDatabase(file, backup.entries.size, sha256(file))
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
