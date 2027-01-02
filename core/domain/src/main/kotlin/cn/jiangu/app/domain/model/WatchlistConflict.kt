package cn.jiangu.app.domain.model

import java.time.Instant
import java.util.UUID

/** A locally dirty watchlist entry and the newest remote snapshot that conflicts with it. */
data class WatchlistConflict(
    val accountId: UUID,
    val entryId: UUID,
    val localEntry: WatchlistEntry,
    val remoteEntry: WatchlistEntry,
    val remoteRevision: Long,
    val changeId: Long,
    val receivedAt: Instant
)

enum class ConflictResolution {
    /** Keep local content and rebase its queued mutations onto the selected remote revision. */
    KEEP_LOCAL,
    /** Replace local content with the selected remote snapshot and discard its queued mutations. */
    ACCEPT_REMOTE
}
