package cn.jiangu.app.domain

import cn.jiangu.app.domain.model.*
import cn.jiangu.app.domain.validation.QuoteIntegrityChecker
import cn.jiangu.app.domain.validation.QuoteIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class QuoteIntegrityCheckerTest {
    private val timestamp = Instant.parse("2026-12-27T09:30:00Z")

    private fun quote(
        lastPrice: Long? = 1234L,
        previousClose: Long? = 1200L,
        volume: Long? = 100L,
        amount: Long? = 123_400L,
        asOf: Instant? = timestamp,
        source: String? = "fixture",
        quality: QuoteQuality = QuoteQuality.DELAYED,
        change: Int? = 283
    ) = Quote(
        securityId = SecurityId("SSE:600000"),
        lastPrice = lastPrice,
        previousClose = previousClose,
        changeBasisPoints = change,
        volumeShares = volume,
        amountFen = amount,
        asOf = asOf,
        sourceId = source,
        quality = quality
    )

    @Test fun acceptsWellFormedDelayedQuote() {
        assertTrue(QuoteIntegrityChecker.inspect(quote()).isStructurallyValid)
    }

    @Test fun rejectsMissingSourceAndTimestamp() {
        val result = QuoteIntegrityChecker.inspect(quote(source = " ", asOf = null))
        assertEquals(
            setOf(QuoteIssue.MISSING_SOURCE, QuoteIssue.MISSING_TIMESTAMP),
            result.issues.toSet()
        )
    }

    @Test fun rejectsNegativeVolumeAndAmount() {
        val result = QuoteIntegrityChecker.inspect(quote(volume = -1L, amount = -1L))
        assertEquals(
            setOf(QuoteIssue.NEGATIVE_VOLUME, QuoteIssue.NEGATIVE_AMOUNT),
            result.issues.toSet()
        )
    }

    @Test fun rejectsOutOfOrderQuote() {
        val previous = timestamp.plusSeconds(60)
        val result = QuoteIntegrityChecker.inspect(quote(), previousAsOf = previous)
        assertTrue(result.issues.contains(QuoteIssue.OUT_OF_ORDER))
    }

    @Test fun missingQuoteMustNotCarryLastPrice() {
        val result = QuoteIntegrityChecker.inspect(quote(quality = QuoteQuality.MISSING))
        assertTrue(result.issues.contains(QuoteIssue.MISSING_QUALITY_WITH_PRICE))
    }
    @Test fun rejectsNonPositivePricesAndChangeWithoutValidPreviousClose() {
        val result = QuoteIntegrityChecker.inspect(
            quote(lastPrice = 0L, previousClose = 0L, change = 1)
        )
        assertEquals(
            setOf(
                QuoteIssue.NON_POSITIVE_LAST_PRICE,
                QuoteIssue.NON_POSITIVE_PREVIOUS_CLOSE,
                QuoteIssue.CHANGE_WITHOUT_PREVIOUS_CLOSE
            ),
            result.issues.toSet()
        )
    }

    @Test fun rejectsInvalidQualityEvenWhenOtherFieldsArePresent() {
        val result = QuoteIntegrityChecker.inspect(quote(quality = QuoteQuality.INVALID))
        assertEquals(listOf(QuoteIssue.INVALID_QUALITY), result.issues)
    }

    @Test fun acceptsMissingQuoteWithoutPriceOrProviderMetadata() {
        val result = QuoteIntegrityChecker.inspect(
            quote(
                lastPrice = null,
                asOf = null,
                source = null,
                quality = QuoteQuality.MISSING,
                change = null
            )
        )
        assertTrue(result.isStructurallyValid)
    }

    @Test fun acceptsEqualTimestampsAsNotOutOfOrder() {
        val result = QuoteIntegrityChecker.inspect(quote(), previousAsOf = timestamp)
        assertTrue(result.isStructurallyValid)
    }

}
