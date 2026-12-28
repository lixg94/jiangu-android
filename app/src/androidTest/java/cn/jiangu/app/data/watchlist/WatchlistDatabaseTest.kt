package cn.jiangu.app.data.watchlist

import android.content.ContentValues
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.RemoteWatchlistChange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WatchlistDatabaseTest {
    private lateinit var database: WatchlistDatabase
    private lateinit var repository: SqliteWatchlistRepository

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)
    }

    @After fun tearDown() {
        database.close()
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase(WatchlistDatabase.DATABASE_NAME)
    }

    private fun entry(symbol: String = "600000"): WatchlistEntry {
        val now = Instant.parse("2026-12-28T10:00:00Z")
        return WatchlistEntry(
            id = UUID.randomUUID(),
            security = Security(SecurityId("SSE:$symbol"), symbol, "测试证券", Exchange.SSE),
            note = "初始研究",
            sortOrder = 1L,
            createdAt = now,
            updatedAt = now
        )
    }

    @Test fun addCommitsEntryAndOutboxTogether() = runBlocking {
        val item = entry()
        repository.add(item)
        assertEquals(listOf(item), repository.listActive())
        val mutations = repository.pending()
        assertEquals(1, mutations.size)
        assertEquals(item.id, mutations.single().entryId)
        assertEquals(SyncOperationType.UPSERT, mutations.single().operation)
    }

    @Test fun entryAndPendingMutationSurviveDatabaseReopen() = runBlocking {
        val item = entry()
        repository.add(item)
        database.close()
        database = WatchlistDatabase(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        repository = SqliteWatchlistRepository(database)
        assertEquals(item, repository.listActive().single())
        assertEquals(item.id, repository.pending().single().entryId)
    }

    @Test fun removeWritesTombstoneAndDeleteMutationThenRestoreQueuesUpsert() = runBlocking {
        val item = entry()
        repository.add(item)
        repository.remove(item.id)
        assertTrue(repository.listActive().isEmpty())

        val create = repository.pending().single()
        assertEquals(SyncOperationType.UPSERT, create.operation)
        repository.acknowledge(mapOf(create.operationId to 1L))
        val deleted = repository.pending().single()
        assertEquals(SyncOperationType.DELETE, deleted.operation)
        assertNotNull(deleted.entry.deletedAt)
        assertEquals(1L, deleted.baseRemoteRevision)

        repository.restore(item.id)
        val deleteOperation = repository.pending().single()
        assertEquals(SyncOperationType.DELETE, deleteOperation.operation)
        repository.acknowledge(mapOf(deleteOperation.operationId to 2L))
        assertEquals(item.id, repository.listActive().single().id)
        val restored = repository.pending().single()
        assertEquals(SyncOperationType.UPSERT, restored.operation)
        assertNull(restored.entry.deletedAt)
        assertEquals(2L, restored.baseRemoteRevision)
    }

    @Test fun acknowledgeRemovesOnlySelectedOperationAndStoresRevision() = runBlocking {
        val first = entry("600000")
        val second = entry("600001")
        repository.add(first)
        repository.add(second)
        val operations = repository.pending()
        val selected = operations.first()
        repository.acknowledge(mapOf(selected.operationId to 7L))

        val remaining = repository.pending()
        assertEquals(1, remaining.size)
        assertEquals(second.id, remaining.single().entryId)
        assertEquals(7L, repository.listActive().first { it.id == first.id }.remoteRevision)
    }

    @Test fun sameEntryMutationsAreSerializedAndInheritAcknowledgedRevision() = runBlocking {
        val item = entry()
        repository.add(item)
        repository.updateNote(item.id, "第一次修改")
        repository.updateNote(item.id, "第二次修改")

        val create = repository.pending().single()
        assertNull(create.baseRemoteRevision)
        repository.acknowledge(mapOf(create.operationId to 6L))

        val firstUpdate = repository.pending().single()
        assertEquals("第一次修改", firstUpdate.entry.note)
        assertEquals(6L, firstUpdate.baseRemoteRevision)
        repository.acknowledge(mapOf(firstUpdate.operationId to 7L))

        val secondUpdate = repository.pending().single()
        assertEquals("第二次修改", secondUpdate.entry.note)
        assertEquals(7L, secondUpdate.baseRemoteRevision)
    }

    @Test fun acknowledgementCannotSkipEarlierMutationForSameEntry() = runBlocking {
        val item = entry()
        repository.add(item)
        repository.updateNote(item.id, "后续修改")

        val create = repository.pending().single()
        val update = database.readableDatabase.query(
            "sync_outbox", arrayOf("operation_id"), "entry_id = ?",
            arrayOf(item.id.toString()), null, null, "rowid ASC", "1, 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            UUID.fromString(cursor.getString(0))
        }

        try {
            repository.acknowledge(mapOf(update to 2L))
            fail("A successor mutation must not be acknowledged before its predecessor")
        } catch (_: IllegalStateException) {
            // Out-of-order acknowledgement is rejected atomically.
        }

        assertEquals(create.operationId, repository.pending().single().operationId)
        repository.acknowledge(mapOf(create.operationId to 1L))
        val successor = repository.pending().single()
        assertEquals(update, successor.operationId)
        assertEquals(1L, successor.baseRemoteRevision)
    }

    @Test fun remotePageAndCursorCommitTogetherAndAreAccountScoped() = runBlocking {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        val remoteA = entry("600010").copy(remoteRevision = 1L)
        val remoteB = entry("600011").copy(remoteRevision = 1L)

        val appliedA = repository.applyRemotePage(
            accountA, 0L, 42L,
            listOf(RemoteWatchlistChange(42L, remoteA.id, 1L, remoteA))
        )
        assertTrue(appliedA.cursorMatched)
        assertEquals(1, appliedA.appliedCount)
        assertEquals(42L, repository.pullCursor(accountA))
        assertEquals(0L, repository.pullCursor(accountB))

        val appliedB = repository.applyRemotePage(
            accountB, 0L, 9L,
            listOf(RemoteWatchlistChange(9L, remoteB.id, 1L, remoteB))
        )
        assertTrue(appliedB.cursorMatched)
        assertEquals(9L, repository.pullCursor(accountB))

        database.close()
        database = WatchlistDatabase(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        repository = SqliteWatchlistRepository(database)
        assertEquals(42L, repository.pullCursor(accountA))
        assertEquals(9L, repository.pullCursor(accountB))
    }

    @Test fun repeatedOrStaleRemoteRevisionCannotOverwriteNewerLocalSnapshot() = runBlocking {
        val account = UUID.randomUUID()
        val item = entry("600020")
        val revisionTwo = item.copy(note = "云端版本二", remoteRevision = 2L)
        val first = repository.applyRemotePage(
            account, 0L, 10L,
            listOf(RemoteWatchlistChange(10L, item.id, 2L, revisionTwo))
        )
        assertEquals(1, first.appliedCount)

        val stale = item.copy(note = "过期版本一", remoteRevision = 1L)
        val second = repository.applyRemotePage(
            account, 10L, 11L,
            listOf(RemoteWatchlistChange(11L, item.id, 1L, stale))
        )
        assertEquals(1, second.ignoredCount)
        assertEquals("云端版本二", repository.listActive().single().note)
        assertEquals(11L, repository.pullCursor(account))
    }

    @Test fun pendingLocalMutationIsPreservedAndRemoteSnapshotBecomesConflict() = runBlocking {
        val account = UUID.randomUUID()
        val local = entry("600030")
        repository.add(local)
        val remote = local.copy(note = "另一设备的修改", remoteRevision = 1L)
        val result = repository.applyRemotePage(
            account, 0L, 12L,
            listOf(RemoteWatchlistChange(12L, local.id, 1L, remote))
        )

        assertEquals(1, result.conflictCount)
        assertEquals("初始研究", repository.listActive().single().note)
        assertEquals(1, repository.pending().size)
        assertEquals(12L, repository.pullCursor(account))
        val conflictCount = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_remote_conflicts WHERE account_id = ? AND entry_id = ?",
            arrayOf(account.toString(), local.id.toString())
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(1, conflictCount)
    }

    @Test fun anyRemotePageWriteFailureRollsBackEarlierRowsAndCursor() = runBlocking {
        val account = UUID.randomUUID()
        val existing = entry("600040")
        repository.add(existing)

        val first = entry("600041").copy(remoteRevision = 1L)
        val duplicateSecurity = entry("600040").copy(
            id = UUID.randomUUID(),
            remoteRevision = 1L
        )
        try {
            repository.applyRemotePage(
                account, 0L, 14L,
                listOf(
                    RemoteWatchlistChange(13L, first.id, 1L, first),
                    RemoteWatchlistChange(14L, duplicateSecurity.id, 1L, duplicateSecurity)
                )
            )
            fail("Expected unique active-security constraint to abort the whole page")
        } catch (_: android.database.SQLException) {
            // Both the first insert and cursor update must roll back.
        }

        assertEquals(0L, repository.pullCursor(account))
        assertFalse(repository.listActive().any { it.id == first.id })
        assertEquals(existing.id, repository.listActive().single().id)
    }

    @Test fun staleWorkerCannotApplyPageAfterAnotherWorkerAdvancedCursor() = runBlocking {
        val account = UUID.randomUUID()
        val item = entry("600050").copy(remoteRevision = 1L)
        val first = repository.applyRemotePage(
            account, 0L, 20L,
            listOf(RemoteWatchlistChange(20L, item.id, 1L, item))
        )
        assertTrue(first.cursorMatched)

        val late = entry("600051").copy(remoteRevision = 1L)
        val staleWorker = repository.applyRemotePage(
            account, 0L, 21L,
            listOf(RemoteWatchlistChange(21L, late.id, 1L, late))
        )
        assertFalse(staleWorker.cursorMatched)
        assertEquals(0, staleWorker.appliedCount)
        assertEquals(20L, staleWorker.cursor)
        assertFalse(repository.listActive().any { it.id == late.id })
    }

    @Test fun failureIncrementsAttemptAndKeepsMutationPending() = runBlocking {
        val item = entry()
        repository.add(item)
        val operation = repository.pending().single()
        repository.recordFailure(operation.operationId, "network unavailable")

        assertEquals(1, repository.pending().size)
        val cursor = database.readableDatabase.query(
            "sync_outbox", arrayOf("attempt_count", "last_error"),
            "operation_id = ?", arrayOf(operation.operationId.toString()),
            null, null, null
        )
        cursor.use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
            assertEquals("network unavailable", it.getString(1))
        }
    }

    @Test fun duplicateActiveSecurityRollsBackEntryAndOutboxInsert() = runBlocking {
        repository.add(entry())
        val before = repository.pending().size
        try {
            repository.add(entry())
            fail("Expected duplicate active security to be rejected")
        } catch (_: android.database.SQLException) {
            // Unique partial index rejects the duplicate; transaction must roll back.
        }
        assertEquals(before, repository.pending().size)
        assertEquals(1, repository.listActive().size)
    }


}
