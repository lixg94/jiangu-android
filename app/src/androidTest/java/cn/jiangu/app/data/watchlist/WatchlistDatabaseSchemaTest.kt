package cn.jiangu.app.data.watchlist

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WatchlistDatabaseSchemaTest {
    @Test fun currentSchemaInstallerCreatesRecoveryReadyVersionFourSchema() {
        val db = SQLiteDatabase.create(null)
        try {
            WatchlistDatabaseSchema.createCurrentSchema(db)

            val tables = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table'", null
            ).use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            assertTrue(tables.containsAll(setOf(
                "watchlist_entries",
                "sync_outbox",
                "sync_state",
                "sync_remote_conflicts",
                "workspace_state"
            )))

            val entryIndexes = db.rawQuery("PRAGMA index_list('watchlist_entries')", null).use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) put(cursor.getString(1), cursor.getInt(2))
                }
            }
            assertEquals(1, entryIndexes["index_watchlist_active_security"])

            val outboxColumns = db.rawQuery("PRAGMA table_info('sync_outbox')", null).use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(1))
                }
            }
            assertTrue(outboxColumns.containsAll(setOf(
                "operation_id", "entry_id", "operation_type", "account_id"
            )))

            val outboxForeignKeys = db.rawQuery("PRAGMA foreign_key_list('sync_outbox')", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getString(2) to cursor.getString(3))
                }
            }
            assertTrue(outboxForeignKeys.contains("watchlist_entries" to "entry_id"))

            val workspace = db.rawQuery(
                "SELECT singleton_id, account_id FROM workspace_state", null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(1, cursor.getInt(0))
                assertTrue(cursor.isNull(1))
                assertEquals(false, cursor.moveToNext())
                true
            }
            assertTrue(workspace)
        } finally {
            db.close()
        }
    }
}
