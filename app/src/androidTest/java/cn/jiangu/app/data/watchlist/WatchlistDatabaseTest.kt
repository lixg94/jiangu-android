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
        val deleted = repository.pending().last()
        assertEquals(SyncOperationType.DELETE, deleted.operation)
        assertNotNull(deleted.entry.deletedAt)

        repository.restore(item.id)
        assertEquals(item.id, repository.listActive().single().id)
        assertEquals(SyncOperationType.UPSERT, repository.pending().last().operation)
        assertNull(repository.pending().last().entry.deletedAt)
    }

    @Test fun acknowledgeRemovesOnlySelectedOperationAndStoresRevision() = runBlocking {
        val first = entry("600000")
        val second = entry("600001")
        repository.add(first)
        repository.add(second)
        val operations = repository.pending()
        val selected = operations.first()
        repository.acknowledge(mapOf(selected.entryId to 7L), setOf(selected.operationId))

        val remaining = repository.pending()
        assertEquals(1, remaining.size)
        assertEquals(second.id, remaining.single().entryId)
        assertEquals(7L, repository.listActive().first { it.id == first.id }.remoteRevision)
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
    @Test fun corruptionHandlerQuarantinesDatabaseBeforeDefaultCleanup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = database.readableDatabase
        val recoveryDir = java.io.File(context.filesDir, "database-recovery")
        database.onCorruption(source)
        assertTrue("Recovery directory should be created", recoveryDir.isDirectory)
        assertTrue(
            "A quarantined database copy should exist",
            recoveryDir.listFiles()?.any { it.name.endsWith(".db") } == true
        )
        assertTrue(
            "Recovery manifest should exist",
            recoveryDir.listFiles()?.any { it.name.endsWith(".txt") } == true
        )
        database.close()
        recoveryDir.deleteRecursively()
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)
    }

}
