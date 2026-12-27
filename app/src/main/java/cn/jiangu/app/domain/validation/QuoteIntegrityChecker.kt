package cn.jiangu.app.domain.validation

import cn.jiangu.app.domain.model.Quote
import cn.jiangu.app.domain.model.QuoteQuality
import java.time.Instant

enum class QuoteIssue {
    MISSING_SOURCE,
    MISSING_TIMESTAMP,
    NON_POSITIVE_LAST_PRICE,
    NON_POSITIVE_PREVIOUS_CLOSE,
    NEGATIVE_VOLUME,
    NEGATIVE_AMOUNT,
    CHANGE_WITHOUT_PREVIOUS_CLOSE,
    MISSING_QUALITY_WITH_PRICE,
    INVALID_QUALITY,
    OUT_OF_ORDER
}

data class QuoteIntegrityResult(val issues: List<QuoteIssue>) {
    val isStructurallyValid: Boolean get() = issues.isEmpty()
}

/**
 * Deterministic structural checks only. Freshness windows and provider-specific
 * realtime/delayed semantics belong to the source adapter, not this domain check.
 */
object QuoteIntegrityChecker {
    fun inspect(quote: Quote, previousAsOf: Instant? = null): QuoteIntegrityResult {
        val issues = buildList {
            if (quote.quality == QuoteQuality.MISSING) {
                if (quote.lastPrice != null) add(QuoteIssue.MISSING_QUALITY_WITH_PRICE)
            } else {
                if (quote.sourceId.isNullOrBlank()) add(QuoteIssue.MISSING_SOURCE)
                if (quote.asOf == null) add(QuoteIssue.MISSING_TIMESTAMP)
            }

            if (quote.lastPrice != null && quote.lastPrice <= 0L) {
                add(QuoteIssue.NON_POSITIVE_LAST_PRICE)
            }
            if (quote.previousClose != null && quote.previousClose <= 0L) {
                add(QuoteIssue.NON_POSITIVE_PREVIOUS_CLOSE)
            }
            if (quote.volumeShares != null && quote.volumeShares < 0L) {
                add(QuoteIssue.NEGATIVE_VOLUME)
            }
            if (quote.amountFen != null && quote.amountFen < 0L) {
                add(QuoteIssue.NEGATIVE_AMOUNT)
            }
            if (quote.changeBasisPoints != null && (quote.previousClose == null || quote.previousClose <= 0L)) {
                add(QuoteIssue.CHANGE_WITHOUT_PREVIOUS_CLOSE)
            }
            if (quote.quality == QuoteQuality.INVALID) add(QuoteIssue.INVALID_QUALITY)
            if (previousAsOf != null && quote.asOf != null && quote.asOf.isBefore(previousAsOf)) {
                add(QuoteIssue.OUT_OF_ORDER)
            }
        }
        return QuoteIntegrityResult(issues)
    }
}
