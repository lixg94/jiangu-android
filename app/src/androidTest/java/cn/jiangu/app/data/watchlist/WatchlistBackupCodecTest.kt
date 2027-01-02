package cn.jiangu.app.data.watchlist

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WatchlistBackupCodecTest {
    private fun entry(id: String = "11111111-1111-4111-8111-111111111111", securityId: String = "SSE:600000") =
        JSONObject()
            .put("id", id)
            .put("securityId", securityId)
            .put("symbol", "600000")
            .put("securityName", "浦发银行")
            .put("exchange", "SSE")
            .put("board", JSONObject.NULL)
            .put("note", "研究备注")
            .put("sortOrder", 1)
            .put("createdAt", "2026-12-28T10:00:00Z")
            .put("updatedAt", "2026-12-28T10:00:00Z")

    private fun backup(entries: JSONArray = JSONArray().put(entry()), version: Int = 1) =
        JSONObject()
            .put("format", WatchlistBackupCodec.FORMAT)
            .put("formatVersion", version)
            .put("createdAt", "2026-12-30T09:00:00Z")
            .put("entries", entries)
            .toString()

    @Test fun parsesValidatedSnapshotWithoutDatabaseAccess() {
        val parsed = WatchlistBackupCodec.parse(backup())

        assertEquals("2026-12-30T09:00:00Z", parsed.createdAt.toString())
        assertEquals(1, parsed.entries.size)
        assertEquals("SSE:600000", parsed.entries.single().security.id.value)
        assertEquals("研究备注", parsed.entries.single().note)
    }

    @Test fun rejectsUnsupportedFutureFormatVersion() {
        assertThrows(IllegalArgumentException::class.java) {
            WatchlistBackupCodec.parse(backup(version = 2))
        }
    }

    @Test fun rejectsDuplicateEntryIdsAndSecurities() {
        val duplicateIds = JSONArray().put(entry()).put(entry(securityId = "SSE:000001"))
        assertThrows(IllegalArgumentException::class.java) {
            WatchlistBackupCodec.parse(backup(duplicateIds))
        }

        val duplicateSecurities = JSONArray()
            .put(entry())
            .put(entry(id = "22222222-2222-4222-8222-222222222222"))
        assertThrows(IllegalArgumentException::class.java) {
            WatchlistBackupCodec.parse(backup(duplicateSecurities))
        }
    }

    @Test fun rejectsFractionalSortOrderAndMalformedTimestamp() {
        val fractional = entry().put("sortOrder", 1.5)
        assertThrows(IllegalArgumentException::class.java) {
            WatchlistBackupCodec.parse(backup(JSONArray().put(fractional)))
        }

        val malformedTimestamp = entry().put("updatedAt", "not-an-instant")
        assertThrows(RuntimeException::class.java) {
            WatchlistBackupCodec.parse(backup(JSONArray().put(malformedTimestamp)))
        }
    }

    @Test fun rejectsExchangeQualifiedSecurityMismatch() {
        val mismatch = entry().put("securityId", "SZSE:600000")
        assertThrows(IllegalArgumentException::class.java) {
            WatchlistBackupCodec.parse(backup(JSONArray().put(mismatch)))
        }
    }
}
