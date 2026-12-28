package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.SyncMutation
import java.util.UUID

/** Durable delivery contract for local-first mutations. */
interface PendingSyncRepository {
    suspend fun pending(limit: Int = 100): List<SyncMutation>

    /** Acknowledges only the supplied operation IDs and records server revisions atomically. */
    suspend fun acknowledge(remoteRevisionsByEntry: Map<UUID, Long>, operationIds: Set<UUID>)

    /** Records a retryable failure without discarding the mutation. */
    suspend fun recordFailure(operationId: UUID, message: String)
}
