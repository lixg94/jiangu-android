package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.SyncMutation
import java.util.UUID

/** Durable delivery contract for local-first mutations. */
interface PendingSyncRepository {
    suspend fun pending(limit: Int = 100): List<SyncMutation>

    /**
     * Acknowledges operations by their stable operation ID and the server revision returned
     * for that exact operation. Unknown/already-acknowledged IDs are ignored idempotently.
     */
    suspend fun acknowledge(remoteRevisionByOperation: Map<UUID, Long>)

    /** Records a retryable failure without discarding the mutation. */
    suspend fun recordFailure(operationId: UUID, message: String)
}
