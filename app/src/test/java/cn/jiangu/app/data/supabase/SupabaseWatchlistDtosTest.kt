package cn.jiangu.app.data.supabase

import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.SyncMutation
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SupabaseWatchlistDtosTest {
    private val accountId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
    private val entryId = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
    private val operationId = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccccc")
    private val createdAt = Instant.parse("2026-12-28T08:00:00Z")
    private val updatedAt = Instant.parse("2026-12-28T08:05:00.123456Z")

    @Test
    fun mutationRequestUsesExactRpcArgumentAndSnakeCaseContract() {
        val request = SupabaseWatchlistWire.json.parseToJsonElement(
            SupabaseWatchlistWire.encodeMutation(mutation())
        ).jsonObject

        assertEquals(operationId.toString(), request["p_operation_id"]?.toString()?.trim('"'))
        assertEquals("\"UPSERT\"", request["p_operation"]?.toString())
        assertEquals(3, request["p_base_revision"]?.toString()?.toInt())
        assertNull(request["operationId"])
        assertNull(request["baseRemoteRevision"])

        val entry = request["p_entry"]!!.jsonObject
        assertEquals(entryId.toString(), entry["id"]?.toString()?.trim('"'))
        assertEquals("\"SSE:600000\"", entry["security_id"]?.toString())
        assertEquals("\"浦发银行\"", entry["display_name"]?.toString())
        assertEquals("\"SSE\"", entry["exchange"]?.toString())
        assertEquals("2", entry["sort_order"]?.toString())
        assertNull(entry["securityId"])
        assertNull(entry["displayName"])
    }

    @Test
    fun deleteRequestOmitsNullBaseRevisionAndUsesDeleteOperation() {
        val request = SupabaseWatchlistWire.json.parseToJsonElement(
            SupabaseWatchlistWire.encodeMutation(mutation(operation = SyncOperationType.DELETE, baseRevision = null))
        ).jsonObject

        assertEquals("\"DELETE\"", request["p_operation"]?.toString())
        assertFalse(request.containsKey("p_base_revision"))
    }

    @Test
    fun mutationResponseDecodesRpcRowAndMapsOwnedEntry() {
        val payload = """
            [{
              "outcome":"applied",
              "result_revision":4,
              "current_entry":${entryJson()}
            }]
        """.trimIndent()

        val response = SupabaseWatchlistWire.decodeMutationResponse(payload).single()
        assertEquals("applied", response.outcome)
        assertEquals(4L, response.resultRevision)
        val mapped = response.currentEntry!!.toDomain(accountId)
        assertEquals(entryId, mapped.id)
        assertEquals("600000", mapped.security.symbol)
        assertEquals("浦发银行", mapped.security.name)
        assertEquals("研究备注", mapped.note)
        assertEquals(4L, mapped.remoteRevision)
        assertEquals(updatedAt, mapped.updatedAt)
    }

    @Test
    fun pullFeedDecodesSnakeCaseCursorAndEntryFields() {
        val payload = """
            [{
              "change_id":19,
              "entry_id":"$entryId",
              "revision":4,
              "entry":${entryJson()},
              "changed_at":"2026-12-28T08:05:00.123456Z"
            }]
        """.trimIndent()

        val change = SupabaseWatchlistWire.decodeChanges(payload).single()
        assertEquals(19L, change.changeId)
        assertEquals(entryId.toString(), change.entryId)
        assertEquals(4L, change.revision)
        val mapped = change.toDomain(accountId)
        assertEquals(entryId, mapped.entry.id)
        assertEquals(19L, mapped.changeId)
        assertEquals(4L, mapped.revision)
        assertEquals(updatedAt, Instant.parse(change.changedAt))
    }

    @Test
    fun accountMismatchIsRejectedBeforeDomainEntryCanBeUsed() {
        val dto = SupabaseWatchlistWire.json.decodeFromString<SupabaseWatchlistEntryDto>(
            entryJson(userId = "dddddddd-dddd-4ddd-8ddd-dddddddddddd")
        )

        assertThrows(IllegalArgumentException::class.java) {
            dto.toDomain(accountId)
        }
    }

    @Test
    fun malformedSecurityIdentityIsRejectedByDomainValidation() {
        val dto = SupabaseWatchlistWire.json.decodeFromString<SupabaseWatchlistEntryDto>(
            entryJson(securityId = "SZSE:600000")
        )

        assertThrows(IllegalArgumentException::class.java) {
            dto.toDomain(accountId)
        }
    }

    @Test
    fun pullRequestValidatesCursorAndPageSize() {
        val request = SupabaseWatchlistWire.json.parseToJsonElement(
            SupabaseWatchlistWire.encodePullRequest(afterChangeId = 12, limit = 50)
        ).jsonObject

        assertEquals("12", request["p_after_change_id"]?.toString())
        assertEquals("50", request["p_limit"]?.toString())
        assertThrows(IllegalArgumentException::class.java) {
            SupabaseWatchlistWire.encodePullRequest(afterChangeId = -1, limit = 50)
        }
        assertThrows(IllegalArgumentException::class.java) {
            SupabaseWatchlistWire.encodePullRequest(afterChangeId = 0, limit = 501)
        }
    }

    @Test
    fun unknownWireFieldsFailClosedInsteadOfBeingSilentlyIgnored() {
        val payload = entryJson().dropLast(1) + ",\"unexpected\":true}"
        assertThrows(Exception::class.java) {
            SupabaseWatchlistWire.json.decodeFromString<SupabaseWatchlistEntryDto>(payload)
        }
    }

    private fun mutation(
        operation: SyncOperationType = SyncOperationType.UPSERT,
        baseRevision: Long? = 3L
    ) = SyncMutation(
        operationId = operationId,
        entryId = entryId,
        operation = operation,
        baseRemoteRevision = baseRevision,
        entry = WatchlistEntry(
            id = entryId,
            security = Security(
                id = SecurityId("SSE:600000"),
                symbol = "600000",
                name = "浦发银行",
                exchange = Exchange.SSE
            ),
            note = "研究备注",
            sortOrder = 2,
            createdAt = createdAt,
            updatedAt = updatedAt,
            remoteRevision = baseRevision
        ),
        createdAt = updatedAt
    )

    private fun entryJson(
        userId: String = accountId.toString(),
        securityId: String = "SSE:600000"
    ) = """
        {
          "id":"$entryId",
          "user_id":"$userId",
          "security_id":"$securityId",
          "symbol":"600000",
          "display_name":"浦发银行",
          "exchange":"SSE",
          "note":"研究备注",
          "sort_order":2,
          "created_at":"2026-12-28T08:00:00Z",
          "updated_at":"2026-12-28T08:05:00.123456Z",
          "deleted_at":null,
          "revision":4
        }
    """.trimIndent()
}
