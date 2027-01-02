package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.RemotePageApplyResult
import cn.jiangu.app.domain.model.RemoteWatchlistChange
import java.util.UUID

/**
 * Durable per-account pull state. A remote page and its cursor must be committed
 * together so a crash cannot advance the cursor past unapplied data.
 */
interface SyncCursorRepository {
    suspend fun pullCursor(accountId: UUID): Long

    /**
     * Applies the full page and advances the cursor atomically.
     *
     * Returns cursorMatched=false without applying anything when another worker
     * has already moved the cursor away from expectedCursor.
     */
    suspend fun applyRemotePage(
        accountId: UUID,
        expectedCursor: Long,
        newCursor: Long,
        changes: List<RemoteWatchlistChange>
    ): RemotePageApplyResult
}
