package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.ConflictResolution
import cn.jiangu.app.domain.model.WatchlistConflict
import java.time.Instant
import java.util.UUID

/** Account-scoped conflict inspection and explicit, concurrency-checked resolution. */
interface WatchlistConflictRepository {
    /** Returns the newest unresolved remote snapshot for each locally dirty entry. */
    suspend fun conflicts(accountId: UUID): List<WatchlistConflict>

    /**
     * Resolves the latest snapshot only if the local entry still has expectedLocalUpdatedAt.
     * A stale UI decision must fail rather than overwrite edits made after it was displayed.
     */
    suspend fun resolve(
        accountId: UUID,
        entryId: UUID,
        remoteRevision: Long,
        expectedLocalUpdatedAt: Instant,
        resolution: ConflictResolution
    )
}
