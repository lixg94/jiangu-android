package cn.jiangu.app.domain.model

import java.time.Instant
import java.util.UUID

data class WatchlistEntry(
    val id: UUID,
    val security: Security,
    val note: String = "",
    val sortOrder: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
    val deletedAt: Instant? = null,
    val remoteRevision: Long? = null
)

enum class SyncOperationType { UPSERT, DELETE }

data class SyncMutation(
    val operationId: UUID,
    val entryId: UUID,
    val operation: SyncOperationType,
    val baseRemoteRevision: Long?,
    val entry: WatchlistEntry,
    val createdAt: Instant
)

sealed interface WatchlistValidationResult {
    data object Valid : WatchlistValidationResult
    data class Invalid(val reason: String) : WatchlistValidationResult
}

object WatchlistValidator {
    private val symbolPattern = Regex("^[0-9]{6}$")

    fun validateSecurity(security: Security): WatchlistValidationResult {
        // Match the server contract exactly: surrounding whitespace is invalid.
        val symbol = security.symbol
        if (!symbolPattern.matches(symbol)) {
            return WatchlistValidationResult.Invalid("证券代码必须为 6 位数字")
        }
        if (security.name.isBlank()) {
            return WatchlistValidationResult.Invalid("证券名称不能为空")
        }
        val expectedId = "${security.exchange.name}:$symbol"
        if (security.id.value != expectedId) {
            return WatchlistValidationResult.Invalid("证券标识必须与交易所和代码一致")
        }
        if (security.name.length > 80) {
            return WatchlistValidationResult.Invalid("证券名称不能超过 80 个字符")
        }
        return WatchlistValidationResult.Valid
    }

    fun validateEntry(entry: WatchlistEntry): WatchlistValidationResult {
        val securityResult = validateSecurity(entry.security)
        if (securityResult !is WatchlistValidationResult.Valid) return securityResult
        if (entry.note.length > 2_000) {
            return WatchlistValidationResult.Invalid("研究备注不能超过 2000 个字符")
        }
        if (entry.remoteRevision != null && entry.remoteRevision < 1L) {
            return WatchlistValidationResult.Invalid("云端版本号必须大于 0")
        }
        if (entry.updatedAt.isBefore(entry.createdAt)) {
            return WatchlistValidationResult.Invalid("更新时间不能早于创建时间")
        }
        if (entry.deletedAt != null && entry.deletedAt.isBefore(entry.createdAt)) {
            return WatchlistValidationResult.Invalid("删除时间不能早于创建时间")
        }
        return WatchlistValidationResult.Valid
    }
}

/** A single immutable change-feed item returned by the authenticated remote API. */
data class RemoteWatchlistChange(
    val changeId: Long,
    val entryId: UUID,
    val revision: Long,
    val entry: WatchlistEntry
)

/** Outcome of applying one remote page and its cursor in a single local transaction. */
data class RemotePageApplyResult(
    val cursorMatched: Boolean,
    val appliedCount: Int,
    val conflictCount: Int,
    val ignoredCount: Int,
    val cursor: Long
)
