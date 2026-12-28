package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.SyncMutation
import java.util.UUID

/** Durable delivery contract scoped to the one account bound to this local workspace. */
interface PendingSyncRepository {
    suspend fun pending(accountId: UUID, limit: Int = 100): List<SyncMutation>

    /** Acknowledges only mutations owned by accountId; cross-account IDs must fail closed. */
    suspend fun acknowledge(accountId: UUID, remoteRevisionByOperation: Map<UUID, Long>)

    /** Records a retryable failure only for a mutation owned by accountId. */
    suspend fun recordFailure(accountId: UUID, operationId: UUID, message: String)
}
