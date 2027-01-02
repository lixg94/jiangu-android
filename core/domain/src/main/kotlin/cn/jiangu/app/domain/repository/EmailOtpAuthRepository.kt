package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.AuthSession
import java.util.UUID

/**
 * Provider boundary for email OTP authentication.
 *
 * Implementations must keep access/refresh tokens inside the platform adapter,
 * never expose them to UI/domain models, and persist them only through a
 * platform-backed secure session store.
 */
interface EmailOtpAuthRepository {
    /** Sends an email OTP or magic-link challenge; does not create a local session. */
    suspend fun requestEmailOtp(email: String)

    /** Verifies the one-time code and returns non-secret session metadata. */
    suspend fun verifyEmailOtp(email: String, token: String): AuthSession

    /** Restores and refreshes a persisted session when possible. */
    suspend fun restoreSession(): AuthSession?

    /** Revokes the remote session when online and always clears local credentials. */
    suspend fun signOut()
}

/** Prevents an authenticated identity from crossing a device-local workspace boundary. */
class WorkspaceAccountMismatchException(
    val boundAccountId: UUID,
    val authenticatedAccountId: UUID
) : IllegalStateException(
    "Authenticated account does not match the account bound to this local workspace"
)

/**
 * Enforces the immutable local workspace account binding after authentication.
 *
 * A never-bound workspace is intentionally not claimed here: adoption requires
 * a separate explicit user confirmation. A mismatched account is signed out
 * before the session can be exposed to sync orchestration.
 */
class WorkspaceAuthGuard(
    private val authRepository: EmailOtpAuthRepository,
    private val workspaceRepository: LocalWorkspaceAccountRepository
) {
    suspend fun verifyEmailOtp(email: String, token: String): AuthSession {
        val session = authRepository.verifyEmailOtp(email, token)
        return enforceWorkspaceBinding(session)
    }

    suspend fun restoreSession(): AuthSession? {
        val session = authRepository.restoreSession() ?: return null
        return enforceWorkspaceBinding(session)
    }

    suspend fun signOut() {
        authRepository.signOut()
    }

    private suspend fun enforceWorkspaceBinding(session: AuthSession): AuthSession {
        val boundAccountId = workspaceRepository.boundAccountId()
        if (boundAccountId != null && boundAccountId != session.account.id) {
            authRepository.signOut()
            throw WorkspaceAccountMismatchException(
                boundAccountId = boundAccountId,
                authenticatedAccountId = session.account.id
            )
        }
        return session
    }
}
