package cn.jiangu.app.data.watchlist

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class WatchlistRecoveryBackupPreviewTest {
    private fun backup(note: String = "preview-safe"): String =
        JSONObject()
            .put("format", WatchlistBackupCodec.FORMAT)
            .put("formatVersion", WatchlistBackupCodec.FORMAT_VERSION)
            .put("createdAt", "2026-12-30T09:00:00Z")
            .put(
                "entries",
                JSONArray().put(
                    JSONObject()
                        .put("id", "11111111-1111-4111-8111-111111111111")
                        .put("securityId", "SSE:600000")
                        .put("symbol", "600000")
                        .put("securityName", "浦发银行")
                        .put("exchange", "SSE")
                        .put("board", JSONObject.NULL)
                        .put("note", note)
                        .put("sortOrder", 1)
                        .put("createdAt", "2026-12-28T10:00:00Z")
                        .put("updatedAt", "2026-12-29T10:00:00Z")
                )
            ).toString()

    @Test fun previewParsesBackupWithoutDatabaseAccessAndBindsExactBytes() {
        val json = backup()
        val preview = WatchlistRecoveryBackupPreviewer.create(json)

        assertEquals(1, preview.entryCount)
        assertEquals("2026-12-30T09:00:00Z", preview.createdAt)
        assertEquals(64, preview.contentSha256.length)
        assertEquals(1, WatchlistRecoveryBackupPreviewer.validateUnchanged(preview, json).entries.size)
    }

    @Test fun confirmationRejectsValidBackupChangedAfterPreview() {
        val preview = WatchlistRecoveryBackupPreviewer.create(backup())
        assertThrows(IllegalStateException::class.java) {
            WatchlistRecoveryBackupPreviewer.validateUnchanged(preview, backup("changed after preview"))
        }
    }

    @Test fun confirmationRejectsByteChangedBackupEvenWhenLogicalDataIsEquivalent() {
        val json = backup()
        val preview = WatchlistRecoveryBackupPreviewer.create(json)
        assertThrows(IllegalStateException::class.java) {
            WatchlistRecoveryBackupPreviewer.validateUnchanged(preview, "$json ")
        }
    }
}
