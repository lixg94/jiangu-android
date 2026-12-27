package cn.jiangu.app.domain

import cn.jiangu.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class QuoteContractTest {
    @Test fun moneyUsesIntegerFenAndExplicitQuality() {
        val quote = Quote(
            securityId = SecurityId("SSE:600000"),
            lastPrice = 1234L,
            previousClose = 1200L,
            changeBasisPoints = 283,
            volumeShares = 1000L,
            amountFen = 1_234_000L,
            asOf = Instant.parse("2026-12-27T09:30:00Z"),
            sourceId = "fixture",
            quality = QuoteQuality.DELAYED
        )
        assertEquals(1234L, quote.lastPrice)
        assertEquals(QuoteQuality.DELAYED, quote.quality)
    }
}
