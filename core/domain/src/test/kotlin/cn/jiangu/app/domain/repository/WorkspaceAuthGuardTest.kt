package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.AuthSession
import cn.jiangu.app.domain.model.AuthenticatedAccount
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkspaceAuthGuardTest {
    private val boundAccountId = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
    private val otherAccountId = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")

    @Test
    fun matchingBoundAccountCanRestoreSession() {
        val auth = FakeAuthRepository(session(boundAccountId))
        val guard = WorkspaceAuthGuard(auth, FakeWorkspaceRepository(boundAccountId))

        val restored = runSuspend { guard.restoreSession() }

        assertEquals(boundAccountId, restored?.account?.id)
        assertEquals(0, auth.signOutCalls)
    }

    @Test
    fun mismatchedAccountIsSignedOutBeforeSessionIsReturned() {
        val auth = FakeAuthRepository(session(otherAccountId))
        val guard = WorkspaceAuthGuard(auth, FakeWorkspaceRepository(boundAccountId))

        val error = assertThrows(WorkspaceAccountMismatchException::class.java) {
            runSuspend { guard.verifyEmailOtp("other@example.test", "123456") }
        }

        assertEquals(boundAccountId, error.boundAccountId)
        assertEquals(otherAccountId, error.authenticatedAccountId)
        assertEquals(1, auth.signOutCalls)
    }

    @Test
    fun mismatchedRestoredSessionIsAlsoSignedOut() {
        val auth = FakeAuthRepository(session(otherAccountId))
        val guard = WorkspaceAuthGuard(auth, FakeWorkspaceRepository(boundAccountId))

        assertThrows(WorkspaceAccountMismatchException::class.java) {
            runSuspend { guard.restoreSession() }
        }
        assertEquals(1, auth.signOutCalls)
    }

    @Test
    fun unboundWorkspaceIsNotSilentlyClaimedDuringAuthentication() {
        val workspace = FakeWorkspaceRepository(null)
        val auth = FakeAuthRepository(session(otherAccountId))
        val guard = WorkspaceAuthGuard(auth, workspace)

        val accepted = runSuspend { guard.verifyEmailOtp("new@example.test", "123456") }

        assertEquals(otherAccountId, accepted.account.id)
        assertNull(workspace.claimedAccountId)
        assertEquals(0, auth.signOutCalls)
    }

    private fun session(accountId: UUID) = AuthSession(
        account = AuthenticatedAccount(accountId, "user@example.test"),
        accessTokenExpiresAt = Instant.parse("2026-12-29T12:00:00Z")
    )

    private class FakeWorkspaceRepository(
        private val boundId: UUID?
    ) : LocalWorkspaceAccountRepository {
        var claimedAccountId: UUID? = null

        override suspend fun boundAccountId(): UUID? = boundId

        override suspend fun claim(accountId: UUID, confirmedLocalDataAdoption: Boolean) {
            claimedAccountId = accountId
        }
    }

    private class FakeAuthRepository(
        private val result: AuthSession?
    ) : EmailOtpAuthRepository {
        var signOutCalls = 0

        override suspend fun requestEmailOtp(email: String) = Unit

        override suspend fun verifyEmailOtp(email: String, token: String): AuthSession =
            requireNotNull(result)

        override suspend fun restoreSession(): AuthSession? = result

        override suspend fun signOut() {
            signOutCalls += 1
        }
    }

    private fun <T> runSuspend(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<T>) {
                outcome = result
            }
        })
        return requireNotNull(outcome).getOrThrow()
    }
}
