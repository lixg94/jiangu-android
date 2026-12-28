package cn.jiangu.app.domain.repository

import java.util.UUID

/**
 * Durable per-account pull cursor. Advance only after the corresponding remote page
 * has been applied locally; compare-and-set prevents concurrent workers from skipping pages.
 */
interface SyncCursorRepository {
    suspend fun pullCursor(accountId: UUID): Long

    /** Returns false when another worker already moved the cursor from expectedCursor. */
    suspend fun advancePullCursor(
        accountId: UUID,
        expectedCursor: Long,
        newCursor: Long
    ): Boolean
}
