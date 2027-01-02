package cn.jiangu.app.domain

import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.WatchlistEntry
import cn.jiangu.app.domain.model.WatchlistValidationResult
import cn.jiangu.app.domain.model.WatchlistValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class WatchlistContractTest {
    private val created = Instant.parse("2026-12-28T00:00:00Z")

    private fun entry(
        symbol: String = "600000",
        id: String = "SSE:600000",
        note: String = "观察银行板块",
        updatedAt: Instant = created,
        deletedAt: Instant? = null,
        remoteRevision: Long? = null
    ) = WatchlistEntry(
        id = UUID.fromString("10000000-0000-0000-0000-000000000001"),
        security = Security(SecurityId(id), symbol, "浦发银行", Exchange.SSE),
        note = note,
        sortOrder = 10L,
        createdAt = created,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        remoteRevision = remoteRevision
    )

    @Test fun acceptsExchangeQualifiedAshareIdentity() {
        assertEquals(WatchlistValidationResult.Valid, WatchlistValidator.validateEntry(entry()))
    }

    @Test fun rejectsMalformedSixDigitCode() {
        val result = WatchlistValidator.validateEntry(entry(symbol = "60000"))
        assertTrue(result is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsLeadingWhitespaceInSecurityCode() {
        assertTrue(WatchlistValidator.validateEntry(entry(symbol = " 600000")) is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsTrailingWhitespaceInSecurityCode() {
        assertTrue(WatchlistValidator.validateEntry(entry(symbol = "600000 ")) is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsSurroundingWhitespaceInSecurityCode() {
        assertTrue(WatchlistValidator.validateEntry(entry(symbol = " 600000 ")) is WatchlistValidationResult.Invalid)
    }
    @Test fun rejectsSecurityIdThatDoesNotMatchExchangeAndCode() {
        val result = WatchlistValidator.validateEntry(entry(id = "SZSE:600000"))
        assertTrue(result is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsBlankSecurityName() {
        val invalid = entry().copy(security = entry().security.copy(name = "  "))
        assertTrue(WatchlistValidator.validateEntry(invalid) is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsOversizedResearchNote() {
        assertTrue(WatchlistValidator.validateEntry(entry(note = "x".repeat(2_001))) is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsRemoteRevisionBelowOne() {
        assertTrue(WatchlistValidator.validateEntry(entry(remoteRevision = 0L)) is WatchlistValidationResult.Invalid)
    }

    @Test fun rejectsUpdatedAtBeforeCreatedAt() {
        val earlier = Instant.parse("2026-12-27T23:59:59Z")
        assertTrue(WatchlistValidator.validateEntry(entry(updatedAt = earlier)) is WatchlistValidationResult.Invalid)
    }

    @Test fun acceptsTombstoneAndPositiveRemoteRevision() {
        val deleted = Instant.parse("2026-12-28T01:00:00Z")
        val valid = entry(updatedAt = deleted, deletedAt = deleted, remoteRevision = 2L)
        assertEquals(WatchlistValidationResult.Valid, WatchlistValidator.validateEntry(valid))
    }
}