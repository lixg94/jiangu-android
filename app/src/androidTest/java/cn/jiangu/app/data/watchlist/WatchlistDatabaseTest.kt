package cn.jiangu.app.data.watchlist

import android.content.ContentValues
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.jiangu.app.domain.model.Exchange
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

    @Test fun pullCursorIsDurableAccountScopedAndCompareAndSet() = runBlocking {
        val accountA = UUID.randomUUID()
        val accountB = UUID.randomUUID()
        assertEquals(0L, repository.pullCursor(accountA))
        assertEquals(0L, repository.pullCursor(accountB))

        assertTrue(repository.advancePullCursor(accountA, 0L, 42L))
        assertFalse(repository.advancePullCursor(accountA, 0L, 80L))
        assertEquals(42L, repository.pullCursor(accountA))
        assertEquals(0L, repository.pullCursor(accountB))

        assertTrue(repository.advancePullCursor(accountB, 0L, 9L))
        database.close()
        database = WatchlistDatabase(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        repository = SqliteWatchlistRepository(database)
        assertEquals(42L, repository.pullCursor(accountA))
        assertEquals(9L, repository.pullCursor(accountB))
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
