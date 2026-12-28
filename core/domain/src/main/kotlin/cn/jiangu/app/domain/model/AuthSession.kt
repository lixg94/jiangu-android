package cn.jiangu.app.domain.model

import java.time.Instant
import java.util.UUID

/**
 * Safe, provider-neutral view of an authenticated account.
 *
 * Access and refresh tokens are deliberately excluded. They belong exclusively
 * to the platform authentication adapter and its secure session store.
 */
data class AuthenticatedAccount(
    val id: UUID,
    val email: String
) {
    init {
        require(email.isNotBlank()) { "Account email cannot be blank" }
    }
}

/** Non-secret session metadata exposed to application and UI layers. */
data class AuthSession(
    val account: AuthenticatedAccount,
    val accessTokenExpiresAt: Instant
)

sealed interface AuthSessionState {
    data object SignedOut : AuthSessionState
    data class AwaitingEmailOtp(val email: String) : AuthSessionState
    data class SignedIn(val session: AuthSession) : AuthSessionState
}
