package cn.jiangu.app.data.watchlist

import android.database.sqlite.SQLiteDatabase

/**
 * Deterministic current-schema installer shared by the normal helper and the isolated
 * recovery staging helper. Migrations remain owned by WatchlistDatabase.
 */
internal object WatchlistDatabaseSchema {
    fun createCurrentSchema(db: SQLiteDatabase) {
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
        db.execSQL("""CREATE TABLE sync_state (
            state_key TEXT PRIMARY KEY NOT NULL,
            long_value INTEGER NOT NULL CHECK(long_value >= 0)
        )""".trimIndent())
        db.execSQL("""CREATE TABLE sync_remote_conflicts (
            account_id TEXT NOT NULL,
            entry_id TEXT NOT NULL,
            remote_revision INTEGER NOT NULL CHECK(remote_revision > 0),
            change_id INTEGER NOT NULL CHECK(change_id > 0),
            remote_entry_json TEXT NOT NULL,
            received_at TEXT NOT NULL,
            PRIMARY KEY(account_id, entry_id, remote_revision)
        )""".trimIndent())
        db.execSQL("""CREATE INDEX index_sync_remote_conflicts_account
            ON sync_remote_conflicts(account_id, change_id)""".trimIndent())
        db.execSQL("""CREATE TABLE workspace_state (
            singleton_id INTEGER PRIMARY KEY NOT NULL CHECK(singleton_id = 1),
            account_id TEXT
        )""".trimIndent())
        db.execSQL("INSERT INTO workspace_state(singleton_id, account_id) VALUES(1, NULL)")
        db.execSQL("ALTER TABLE sync_outbox ADD COLUMN account_id TEXT")
        db.execSQL("""CREATE INDEX index_sync_outbox_account_created
            ON sync_outbox(account_id, created_at, operation_id)""".trimIndent())
    }
}
