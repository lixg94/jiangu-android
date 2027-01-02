package cn.jiangu.app.domain.repository

import java.util.UUID

/**
 * Owns the immutable cloud-account association of this device-local data workspace.
 * A null account means the user has not linked this local dataset to cloud sync.
 */
interface LocalWorkspaceAccountRepository {
    suspend fun boundAccountId(): UUID?

    /**
     * Binds the workspace once. Existing local data requires explicit user confirmation.
     * Repeating the same account is idempotent; a different account must be rejected.
     */
    suspend fun claim(accountId: UUID, confirmedLocalDataAdoption: Boolean)
}
