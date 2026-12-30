package cn.jiangu.app.data.watchlist

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WatchlistRecoveryDatabaseTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun backup(entries: JSONArray = JSONArray().put(
        JSONObject()
            .put("id", "11111111-1111-4111-8111-111111111111")
            .put("securityId", "SSE:600000")
            .put("symbol", "600000")
            .put("securityName", "浦发银行")
            .put("exchange", "SSE")
            .put("board", JSONObject.NULL)
            .put("note", "恢复测试")
            .put("sortOrder", 3)
            .put("createdAt", "2026-12-28T10:00:00Z")
            .put("updatedAt", "2026-12-29T10:00:00Z")
    )) = WatchlistBackupCodec.parse(
        JSONObject()
            .put("format", WatchlistBackupCodec.FORMAT)
            .put("formatVersion", WatchlistBackupCodec.FORMAT_VERSION)
            .put("createdAt", "2026-12-30T09:00:00Z")
            .put("entries", entries)
            .toString()
    )

    private fun stagingName() = "test-${UUID.randomUUID()}.recovery-staging.db"

    private fun removeFiles(name: String) {
        val file = context.getDatabasePath(name)
        listOf(file, File("${file.path}-wal"), File("${file.path}-shm"), File("${file.path}-journal"))
            .forEach { it.delete() }
    }

    @Test fun stageCreatesVerifiedUnboundDatabaseWithoutSyncMetadata() {
        val name = stagingName()
        try {
            val staged = WatchlistRecoveryDatabase.stage(context, name, backup())
            assertTrue(staged.file.isFile)
            assertEquals(1, staged.entryCount)
            assertEquals(64, staged.sha256.length)
            assertFalse(File("${staged.file.path}-wal").exists())
            assertFalse(File("${staged.file.path}-shm").exists())
            assertFalse(File("${staged.file.path}-journal").exists())

            val db = SQLiteDatabase.openDatabase(
                staged.file.path, null, SQLiteDatabase.OPEN_READONLY
            )
            try {
                assertEquals(1L, db.rawQuery("SELECT COUNT(*) FROM watchlist_entries", null).use {
                    assertTrue(it.moveToFirst()); it.getLong(0)
                })
                assertEquals(0L, db.rawQuery("SELECT COUNT(*) FROM sync_outbox", null).use {
                    assertTrue(it.moveToFirst()); it.getLong(0)
                })
                assertEquals(0L, db.rawQuery("SELECT COUNT(*) FROM sync_state", null).use {
                    assertTrue(it.moveToFirst()); it.getLong(0)
                })
                assertEquals(0L, db.rawQuery("SELECT COUNT(*) FROM sync_remote_conflicts", null).use {
                    assertTrue(it.moveToFirst()); it.getLong(0)
                })
                assertTrue(db.rawQuery(
                    "SELECT account_id FROM workspace_state WHERE singleton_id = 1", null
                ).use { it.moveToFirst() && it.isNull(0) })
                assertEquals("ok", db.rawQuery("PRAGMA integrity_check", null).use {
                    assertTrue(it.moveToFirst()); it.getString(0)
                })
            } finally {
                db.close()
            }
        } finally {
            removeFiles(name)
        }
    }

    @Test fun stageAcceptsEmptyBackupAndKeepsWorkspaceUnbound() {
        val name = stagingName()
        try {
            val staged = WatchlistRecoveryDatabase.stage(context, name, backup(JSONArray()))
            assertEquals(0, staged.entryCount)
            assertTrue(staged.file.isFile)
        } finally {
            removeFiles(name)
        }
    }

    @Test fun closedStagingVerifierRejectsChangedDatabaseBytes() {
        val name = stagingName()
        try {
            val validatedBackup = backup()
            val staged = WatchlistRecoveryDatabase.stage(context, name, validatedBackup)
            val changed = SQLiteDatabase.openDatabase(
                staged.file.path, null, SQLiteDatabase.OPEN_READWRITE
            )
            try {
                changed.execSQL(
                    "UPDATE watchlist_entries SET note = ? WHERE id = ?",
                    arrayOf("tampered", "11111111-1111-4111-8111-111111111111")
                )
            } finally {
                changed.close()
            }

            assertThrows(IllegalStateException::class.java) {
                WatchlistRecoveryDatabase.verifyClosedStagingDatabase(staged, validatedBackup)
            }
        } finally {
            removeFiles(name)
        }
    }

    @Test fun stageRefusesToOverwriteExistingStagingDatabase() {
        val name = stagingName()
        val existing = context.getDatabasePath(name)
        try {
            existing.parentFile?.mkdirs()
            existing.writeText("do-not-overwrite")
            assertThrows(IllegalStateException::class.java) {
                WatchlistRecoveryDatabase.stage(context, name, backup())
            }
            assertEquals("do-not-overwrite", existing.readText())
        } finally {
            removeFiles(name)
        }
    }
}
