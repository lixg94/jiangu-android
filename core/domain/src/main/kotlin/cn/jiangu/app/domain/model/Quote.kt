package cn.jiangu.app.domain.model

import java.time.Instant

enum class QuoteQuality { REALTIME, DELAYED, STALE, MISSING, INVALID }

data class Quote(
    val securityId: SecurityId,
    val lastPrice: Long?, // integer fen; never floating-point money
    val previousClose: Long?,
    val changeBasisPoints: Int?,
    val volumeShares: Long?,
    val amountFen: Long?,
    val asOf: Instant?,
    val sourceId: String?,
    val quality: QuoteQuality
)
