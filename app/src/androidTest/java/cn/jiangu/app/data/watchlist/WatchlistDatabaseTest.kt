package cn.jiangu.app.data.watchlist

import android.content.ContentValues
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.ConflictResolution
import cn.jiangu.app.domain.model.RemoteWatchlistChange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WatchlistDatabaseTest {
    private lateinit var database: WatchlistDatabase
    private lateinit var repository: SqliteWatchlistRepository
    private val workspaceAccount = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        WatchlistDatabaseCorruptionGuard.markerFile(context, WatchlistDatabase.DATABASE_NAME).delete()
        WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(context, WatchlistDatabase.DATABASE_NAME).deleteRecursively()
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)
        runBlocking { repository.claim(workspaceAccount, confirmedLocalDataAdoption = false) }
    }

    @After fun tearDown() {
        database.close()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        WatchlistDatabaseCorruptionGuard.markerFile(context, WatchlistDatabase.DATABASE_NAME).delete()
        WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(context, WatchlistDatabase.DATABASE_NAME).deleteRecursively()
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

    private fun createIncidentFixture(
        fileContents: Map<String, ByteArray> = mapOf(WatchlistDatabase.DATABASE_NAME to byteArrayOf(1, 2, 3, 4))
    ): File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val incidentId = UUID.randomUUID().toString()
        val createdAt = "2026-12-30T09:00:00Z"
        val root = WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(context, WatchlistDatabase.DATABASE_NAME)
        val directory = File(root, incidentId)
        assertTrue(directory.mkdirs())
        val manifestFiles = org.json.JSONArray()
        fileContents.forEach { (name, bytes) ->
            File(directory, name).writeBytes(bytes)
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(bytes).joinToString("") { "%02x".format(it) }
            manifestFiles.put(
                JSONObject().put("name", name).put("length", bytes.size).put("sha256", digest)
            )
        }
        File(directory, "manifest.json").writeText(
            JSONObject().put("incidentId", incidentId).put("createdAt", createdAt)
                .put("files", manifestFiles).toString()
        )
        WatchlistDatabaseCorruptionGuard.markerFile(context, WatchlistDatabase.DATABASE_NAME)
            .writeText(
                JSONObject().put("incidentId", incidentId).put("createdAt", createdAt)
                    .put("status", "preserved").put("incidentDirectory", directory.absolutePath)
                    .toString()
            )
        return directory
    }

    private fun resetToUnboundWorkspace() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database.close()
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)
    }

    @Test fun recoveryMarkerTransitionsUseCompareAndSetAndPreserveIncidentIdentity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture()
        val guard = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
        val before = guard.readIncidentStatus()!!
        val started = guard.transitionRecoveryStatus(
            incidentId = before.incidentId!!,
            expectedStatus = "preserved",
            newStatus = "recovery_in_progress"
        )
        assertEquals(before.incidentId, started.incidentId)
        assertEquals(before.createdAt, started.createdAt)
        assertEquals(before.incidentDirectory, started.incidentDirectory)
        assertEquals("recovery_in_progress", started.status)
        assertTrue(guard.isQuarantined())

        val failed = guard.transitionRecoveryStatus(
            incidentId = before.incidentId,
            expectedStatus = "recovery_in_progress",
            newStatus = "recovery_failed",
            failureType = "test_failure"
        )
        assertEquals(before.incidentId, failed.incidentId)
        assertEquals(before.incidentDirectory, failed.incidentDirectory)
        assertEquals("recovery_failed", failed.status)
        assertEquals("test_failure", failed.failureType)
        assertTrue(guard.isQuarantined())
    }

    @Test fun recoveryMarkerTransitionRejectsStaleExpectedStatusWithoutMutation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture()
        val guard = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
        val before = guard.readIncidentStatus()!!
        try {
            guard.transitionRecoveryStatus(
                incidentId = before.incidentId!!,
                expectedStatus = "recovery_failed",
                newStatus = "recovery_in_progress"
            )
            fail("A stale expected status must not overwrite the incident marker")
        } catch (expected: IllegalStateException) {
            assertEquals("incident_status_changed", expected.message)
        }
        assertEquals("preserved", guard.readIncidentStatus()?.status)
    }

    @Test fun recoveryMarkerTransitionRejectsUnapprovedStateEdges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture()
        val guard = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
        val incidentId = guard.readIncidentStatus()!!.incidentId!!
        try {
            guard.transitionRecoveryStatus(
                incidentId = incidentId,
                expectedStatus = "preserved",
                newStatus = "recovered"
            )
            fail("Preserved incidents cannot jump directly to recovered")
        } catch (expected: IllegalArgumentException) {
            assertEquals("recovery_status_transition_not_allowed", expected.message)
        }
        assertEquals("preserved", guard.readIncidentStatus()?.status)
    }

    @Test fun recoveredMarkerIsRetiredOnlyAfterDurableCompletionRecordAndIsIdempotent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture()
        val guard = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
        val incidentId = guard.readIncidentStatus()!!.incidentId!!

        guard.transitionRecoveryStatus(
            incidentId, "preserved", "recovery_in_progress"
        )
        guard.transitionRecoveryStatus(
            incidentId, "recovery_in_progress", "recovered"
        )
        val completion = WatchlistRecoveryCompletion(
            incidentId = incidentId,
            completedAt = "2026-12-31T01:00:00Z",
            databaseName = WatchlistDatabase.DATABASE_NAME,
            databaseSha256 = "a".repeat(64),
            backupSha256 = "b".repeat(64),
            entryCount = 3,
            schemaVersion = WatchlistDatabase.DATABASE_VERSION
        )

        assertEquals(completion, guard.finalizeRecoveredIncident(completion))
        assertFalse(WatchlistDatabaseCorruptionGuard.markerFile(
            context, WatchlistDatabase.DATABASE_NAME
        ).exists())
        assertFalse(guard.isQuarantined())
        val records = context.noBackupFilesDir.listFiles().orEmpty().filter {
            it.name.startsWith("${WatchlistDatabase.DATABASE_NAME}.recovery-completion-")
        }
        assertEquals(1, records.size)
        val persisted = JSONObject(records.single().readText())
        assertEquals(incidentId, persisted.getString("incidentId"))
        assertEquals("a".repeat(64), persisted.getString("databaseSha256"))

        // Simulates the caller retrying after process death immediately after marker deletion.
        assertEquals(completion, guard.finalizeRecoveredIncident(completion))
    }

    @Test fun recoveredMarkerCannotBeRetiredWithoutRecoveredState() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture()
        val guard = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
        val incidentId = guard.readIncidentStatus()!!.incidentId!!
        val completion = WatchlistRecoveryCompletion(
            incidentId = incidentId,
            completedAt = "2026-12-31T01:00:00Z",
            databaseName = WatchlistDatabase.DATABASE_NAME,
            databaseSha256 = "a".repeat(64),
            backupSha256 = "b".repeat(64),
            entryCount = 0,
            schemaVersion = WatchlistDatabase.DATABASE_VERSION
        )

        val failure = assertThrows(IllegalStateException::class.java) {
            guard.finalizeRecoveredIncident(completion)
        }
        assertEquals("incident_not_recovered", failure.message)
        assertEquals("preserved", guard.readIncidentStatus()?.status)
        assertTrue(WatchlistDatabaseCorruptionGuard.markerFile(
            context, WatchlistDatabase.DATABASE_NAME
        ).isFile)
        assertTrue(guard.isQuarantined())
    }

    @Test fun corruptionIncidentStatusReadsMarkerWithoutOpeningDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val marker = WatchlistDatabaseCorruptionGuard.markerFile(context, WatchlistDatabase.DATABASE_NAME)
        marker.writeText(
            JSONObject()
                .put("incidentId", "incident-test")
                .put("createdAt", "2026-12-30T08:00:00Z")
                .put("status", "preserved")
                .put("incidentDirectory", "/private/incident")
                .toString()
        )

        val status = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
            .readIncidentStatus()

        assertNotNull(status)
        assertEquals("incident-test", status?.incidentId)
        assertEquals("preserved", status?.status)
        assertEquals("/private/incident", status?.incidentDirectory)
        assertTrue(marker.isFile)
    }

    @Test fun unreadableCorruptionMarkerProducesVisibleFailClosedStatus() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val marker = WatchlistDatabaseCorruptionGuard.markerFile(context, WatchlistDatabase.DATABASE_NAME)
        marker.writeText("{invalid")

        val guard = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
        val status = guard.readIncidentStatus()

        assertNotNull(status)
        assertEquals("marker_unreadable", status?.status)
        assertTrue(guard.isQuarantined())
    }

    @Test fun incidentCopyVerificationAcceptsMatchingManifestAndChecksums() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture(
            mapOf(
                WatchlistDatabase.DATABASE_NAME to byteArrayOf(1, 2, 3, 4),
                "${WatchlistDatabase.DATABASE_NAME}-wal" to byteArrayOf(5, 6, 7)
            )
        )
        val result = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
            .verifyIncidentCopy()
        assertTrue(result.failureReason.orEmpty(), result.verified)
        assertEquals(2, result.verifiedFiles)
        assertNull(result.failureReason)
    }

    @Test fun incidentCopyVerificationRejectsTamperedFile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = createIncidentFixture()
        File(directory, WatchlistDatabase.DATABASE_NAME).writeBytes(byteArrayOf(9, 9, 9))
        val result = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
            .verifyIncidentCopy()
        assertFalse(result.verified)
        assertEquals("incident_copy_length_mismatch", result.failureReason)
    }

    @Test fun incidentCopyVerificationRejectsSameLengthChecksumTampering() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = createIncidentFixture()
        File(directory, WatchlistDatabase.DATABASE_NAME).writeBytes(byteArrayOf(4, 3, 2, 1))
        val result = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
            .verifyIncidentCopy()
        assertFalse(result.verified)
        assertEquals("incident_copy_checksum_mismatch", result.failureReason)
    }

    @Test fun incidentCopyVerificationRejectsMissingMainDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        createIncidentFixture(mapOf("${WatchlistDatabase.DATABASE_NAME}-wal" to byteArrayOf(1, 2)))
        val result = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
            .verifyIncidentCopy()
        assertFalse(result.verified)
        assertEquals("incident_main_database_missing", result.failureReason)
    }

    @Test fun incidentCopyVerificationRejectsManifestPathTraversal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = createIncidentFixture()
        val manifest = JSONObject(File(directory, "manifest.json").readText())
        manifest.getJSONArray("files").getJSONObject(0).put("name", "../outside.db")
        File(directory, "manifest.json").writeText(manifest.toString())
        val result = WatchlistDatabaseCorruptionGuard(context, WatchlistDatabase.DATABASE_NAME)
            .verifyIncidentCopy()
        assertFalse(result.verified)
        assertEquals("incident_manifest_unsafe_filename", result.failureReason)
    }

    @Test fun logicalBackupExportsUserFieldsButNeverCloudSyncMetadata() = runBlocking {
        val first = entry("600000").copy(note = "含研究备注", remoteRevision = 9L)
        val second = entry("000001").copy(
            security = Security(SecurityId("SZSE:000001"), "000001", "另一只证券", Exchange.SZSE),
            sortOrder = 2L
        )
        repository.add(first)
        repository.add(second)

        val backup = JSONObject(database.exportBackupJson())
        assertEquals(WatchlistDatabase.BACKUP_FORMAT, backup.getString("format"))
        assertEquals(WatchlistDatabase.BACKUP_FORMAT_VERSION, backup.getInt("formatVersion"))
        val entries = backup.getJSONArray("entries")
        assertEquals(2, entries.length())
        val exportedFirst = (0 until entries.length())
            .map { entries.getJSONObject(it) }
            .first { it.getString("id") == first.id.toString() }
        assertEquals("SSE:600000", exportedFirst.getString("securityId"))
        assertEquals("含研究备注", exportedFirst.getString("note"))
        assertFalse(exportedFirst.has("remoteRevision"))
        assertFalse(exportedFirst.has("deletedAt"))
        assertFalse(backup.has("accountId"))
        assertFalse(backup.has("outbox"))
        assertFalse(backup.has("syncState"))
        assertFalse(backup.has("conflicts"))
    }
    @Test fun logicalBackupPreviewAndReplaceImportAreAtomicInUnboundWorkspace() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database.close()
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)

        val first = entry("600000")
        val second = entry("000001").copy(
            security = Security(SecurityId("SZSE:000001"), "000001", "另一只证券", Exchange.SZSE)
        )
        repository.add(first)
        val backup = database.exportBackupJson()
        repository.add(second)

        val preview = database.previewBackupImport(backup)
        assertEquals(1, preview.totalEntries)
        assertEquals(0, preview.newEntries)
        assertEquals(1, preview.duplicateSecurities)
        assertEquals(2, preview.currentEntries)
        assertEquals(2, repository.listActive().size)

        val result = database.importBackup(backup, BackupImportMode.REPLACE)
        assertEquals(1, result.importedEntries)
        assertEquals(BackupImportMode.REPLACE, result.mode)
        assertEquals(listOf(first), repository.listActive())
        val pendingCount = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(0, pendingCount)
    }

    @Test fun logicalBackupMergeAddsOnlyNewSecuritiesAndPreservesLocalRows() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database.close()
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)

        val first = entry("600000")
        val second = entry("000001").copy(
            security = Security(SecurityId("SZSE:000001"), "000001", "另一只证券", Exchange.SZSE)
        )
        repository.add(first)
        repository.add(second)
        val backup = database.exportBackupJson()

        database.close()
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)
        repository.add(first)

        val preview = database.previewBackupImport(backup)
        assertEquals(2, preview.totalEntries)
        assertEquals(1, preview.newEntries)
        assertEquals(1, preview.duplicateSecurities)

        val result = database.importBackup(backup, BackupImportMode.MERGE)
        assertEquals(1, result.importedEntries)
        assertEquals(1, result.skippedExistingSecurities)
        assertEquals(setOf(first.id, second.id), repository.listActive().map { it.id }.toSet())
    }

    @Test fun logicalBackupRoundTripSurvivesDatabaseReopen() = runBlocking {
        resetToUnboundWorkspace()
        val first = entry("600000").copy(note = "往返验证备注", sortOrder = 2L)
        val second = entry("000001").copy(
            security = Security(SecurityId("SZSE:000001"), "000001", "另一只证券", Exchange.SZSE),
            sortOrder = 1L
        )
        repository.add(first)
        repository.add(second)
        val expected = repository.listActive().sortedBy { it.sortOrder }
        val backup = database.exportBackupJson()

        resetToUnboundWorkspace()
        val preview = database.previewBackupImport(backup)
        assertEquals(2, preview.totalEntries)
        assertEquals(2, preview.newEntries)
        database.importBackup(backup, BackupImportMode.REPLACE)
        assertEquals(expected, repository.listActive().sortedBy { it.sortOrder })

        database.close()
        database = WatchlistDatabase(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        repository = SqliteWatchlistRepository(database)
        assertEquals(expected, repository.listActive().sortedBy { it.sortOrder })
    }

    @Test fun fractionalBackupVersionIsRejectedWithoutChangingData() = runBlocking {
        resetToUnboundWorkspace()
        val existing = entry()
        repository.add(existing)
        val fractionalBackup = JSONObject(database.exportBackupJson())
            .put("formatVersion", 1.5)
            .toString()
        try {
            database.importBackup(fractionalBackup, BackupImportMode.REPLACE)
            fail("Fractional format versions must be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("备份版本"))
        }
        assertEquals(listOf(existing), repository.listActive())
    }

    @Test fun fractionalSortOrderIsRejectedWithoutChangingData() = runBlocking {
        resetToUnboundWorkspace()
        val existing = entry()
        repository.add(existing)
        val fractionalBackup = JSONObject(database.exportBackupJson())
        val first = fractionalBackup.getJSONArray("entries").getJSONObject(0)
        first.put("sortOrder", 2.75)
        try {
            database.importBackup(fractionalBackup.toString(), BackupImportMode.REPLACE)
            fail("Fractional sort orders must be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("排序字段"))
        }
        assertEquals(listOf(existing), repository.listActive())
    }

    @Test fun unsupportedFutureBackupVersionIsRejectedWithoutChangingData() = runBlocking {
        resetToUnboundWorkspace()
        val existing = entry()
        repository.add(existing)
        val futureBackup = JSONObject(database.exportBackupJson())
            .put("formatVersion", WatchlistDatabase.BACKUP_FORMAT_VERSION + 1)
            .toString()
        try {
            database.importBackup(futureBackup, BackupImportMode.REPLACE)
            fail("Unknown future format versions must be rejected")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message.orEmpty().contains("备份版本"))
        }
        assertEquals(listOf(existing), repository.listActive())
        assertEquals(1, database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })
    }

    @Test fun invalidBackupUuidIsRejectedWithoutChangingData() = runBlocking {
        resetToUnboundWorkspace()
        val existing = entry()
        repository.add(existing)
        val invalid = JSONObject(database.exportBackupJson())
        invalid.getJSONArray("entries").getJSONObject(0).put("id", "not-a-uuid")
        try {
            database.importBackup(invalid.toString(), BackupImportMode.REPLACE)
            fail("Invalid UUID must be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: UUID parsing fails before any row is changed.
        }
        assertEquals(listOf(existing), repository.listActive())
    }

    @Test fun failedReplaceInsertRollsBackDeletedRowsAndOutbox() = runBlocking {
        resetToUnboundWorkspace()
        val backupFirst = entry("600000")
        val backupSecond = entry("000001").copy(
            security = Security(SecurityId("SZSE:000001"), "000001", "另一只证券", Exchange.SZSE)
        )
        repository.add(backupFirst)
        repository.add(backupSecond)
        val backup = database.exportBackupJson()

        resetToUnboundWorkspace()
        val original = entry("300750").copy(
            security = Security(SecurityId("SZSE:300750"), "300750", "原有本地证券", Exchange.SZSE)
        )
        repository.add(original)
        database.writableDatabase.execSQL(
            """CREATE TRIGGER fail_second_backup_insert
               BEFORE INSERT ON watchlist_entries
               WHEN NEW.symbol = '000001'
               BEGIN SELECT RAISE(ABORT, 'injected backup insert failure'); END"""
        )

        try {
            database.importBackup(backup, BackupImportMode.REPLACE)
            fail("Injected insert failure must abort replace")
        } catch (_: android.database.sqlite.SQLiteConstraintException) {
            // Expected: the enclosing transaction must roll back both deletes and inserts.
        }
        assertEquals(listOf(original), repository.listActive())
        assertEquals(1, database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })
    }

    @Test fun malformedBackupDoesNotChangeLocalData() = runBlocking {
        val before = entry()
        repository.add(before)
        try {
            database.importBackup("{not-json", BackupImportMode.REPLACE)
            fail("Malformed JSON must be rejected")
        } catch (_: org.json.JSONException) {
            // Expected: parsing fails before the write transaction begins.
        }
        assertEquals(listOf(before), repository.listActive())
        assertEquals(1, repository.pending(workspaceAccount).size)
    }

    @Test fun boundWorkspaceRejectsBackupImportBeforeAnyWrite() = runBlocking {
        repository.add(entry())
        val backup = database.exportBackupJson()
        try {
            database.previewBackupImport(backup)
            fail("A cloud-bound workspace must reject portable import")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message.orEmpty().contains("已绑定云账号"))
        }
        assertEquals(1, repository.listActive().size)
        assertEquals(1, repository.pending(workspaceAccount).size)
    }

    @Test fun addCommitsEntryAndOutboxTogether() = runBlocking {
        val item = entry()
        repository.add(item)
        assertEquals(listOf(item), repository.listActive())
        val mutations = repository.pending(workspaceAccount)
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
        assertEquals(item.id, repository.pending(workspaceAccount).single().entryId)
    }

    @Test fun removeWritesTombstoneAndDeleteMutationThenRestoreQueuesUpsert() = runBlocking {
        val item = entry()
        repository.add(item)
        repository.remove(item.id)
        assertTrue(repository.listActive().isEmpty())

        val create = repository.pending(workspaceAccount).single()
        assertEquals(SyncOperationType.UPSERT, create.operation)
        repository.acknowledge(workspaceAccount, mapOf(create.operationId to 1L))
        val deleted = repository.pending(workspaceAccount).single()
        assertEquals(SyncOperationType.DELETE, deleted.operation)
        assertNotNull(deleted.entry.deletedAt)
        assertEquals(1L, deleted.baseRemoteRevision)

        repository.restore(item.id)
        val deleteOperation = repository.pending(workspaceAccount).single()
        assertEquals(SyncOperationType.DELETE, deleteOperation.operation)
        repository.acknowledge(workspaceAccount, mapOf(deleteOperation.operationId to 2L))
        assertEquals(item.id, repository.listActive().single().id)
        val restored = repository.pending(workspaceAccount).single()
        assertEquals(SyncOperationType.UPSERT, restored.operation)
        assertNull(restored.entry.deletedAt)
        assertEquals(2L, restored.baseRemoteRevision)
    }

    @Test fun acknowledgeRemovesOnlySelectedOperationAndStoresRevision() = runBlocking {
        val first = entry("600000")
        val second = entry("600001")
        repository.add(first)
        repository.add(second)
        val operations = repository.pending(workspaceAccount)
        val selected = operations.first()
        repository.acknowledge(workspaceAccount, mapOf(selected.operationId to 7L))

        val remaining = repository.pending(workspaceAccount)
        assertEquals(1, remaining.size)
        assertEquals(second.id, remaining.single().entryId)
        assertEquals(7L, repository.listActive().first { it.id == first.id }.remoteRevision)
    }

    @Test fun sameEntryMutationsAreSerializedAndInheritAcknowledgedRevision() = runBlocking {
        val item = entry()
        repository.add(item)
        repository.updateNote(item.id, "第一次修改")
        repository.updateNote(item.id, "第二次修改")

        val create = repository.pending(workspaceAccount).single()
        assertNull(create.baseRemoteRevision)
        repository.acknowledge(workspaceAccount, mapOf(create.operationId to 6L))

        val firstUpdate = repository.pending(workspaceAccount).single()
        assertEquals("第一次修改", firstUpdate.entry.note)
        assertEquals(6L, firstUpdate.baseRemoteRevision)
        repository.acknowledge(workspaceAccount, mapOf(firstUpdate.operationId to 7L))

        val secondUpdate = repository.pending(workspaceAccount).single()
        assertEquals("第二次修改", secondUpdate.entry.note)
        assertEquals(7L, secondUpdate.baseRemoteRevision)
    }

    @Test fun acknowledgementCannotSkipEarlierMutationForSameEntry() = runBlocking {
        val item = entry()
        repository.add(item)
        repository.updateNote(item.id, "后续修改")

        val create = repository.pending(workspaceAccount).single()
        val update = database.readableDatabase.query(
            "sync_outbox", arrayOf("operation_id"), "entry_id = ?",
            arrayOf(item.id.toString()), null, null, "rowid ASC", "1, 1"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            UUID.fromString(cursor.getString(0))
        }

        try {
            repository.acknowledge(workspaceAccount, mapOf(update to 2L))
            fail("A successor mutation must not be acknowledged before its predecessor")
        } catch (_: IllegalStateException) {
            // Out-of-order acknowledgement is rejected atomically.
        }

        assertEquals(create.operationId, repository.pending(workspaceAccount).single().operationId)
        repository.acknowledge(workspaceAccount, mapOf(create.operationId to 1L))
        val successor = repository.pending(workspaceAccount).single()
        assertEquals(update, successor.operationId)
        assertEquals(1L, successor.baseRemoteRevision)
    }

    @Test fun remotePageAndCursorCommitTogetherWithinBoundWorkspace() = runBlocking {
        val remoteA = entry("600010").copy(remoteRevision = 1L)

        val appliedA = repository.applyRemotePage(
            workspaceAccount, 0L, 42L,
            listOf(RemoteWatchlistChange(42L, remoteA.id, 1L, remoteA))
        )
        assertTrue(appliedA.cursorMatched)
        assertEquals(1, appliedA.appliedCount)
        assertEquals(42L, repository.pullCursor(workspaceAccount))

        val otherAccount = UUID.randomUUID()
        try {
            repository.pullCursor(otherAccount)
            fail("A different account must not read this workspace cursor")
        } catch (_: IllegalStateException) {
            // One local workspace has exactly one cloud-account binding.
        }

        database.close()
        database = WatchlistDatabase(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        repository = SqliteWatchlistRepository(database)
        assertEquals(workspaceAccount, repository.boundAccountId())
        assertEquals(42L, repository.pullCursor(workspaceAccount))
    }

    @Test fun repeatedOrStaleRemoteRevisionCannotOverwriteNewerLocalSnapshot() = runBlocking {
        val account = workspaceAccount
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
        val account = workspaceAccount
        val local = entry("600030")
        repository.add(local)
        val remote = local.copy(note = "另一设备的修改", remoteRevision = 1L)
        val result = repository.applyRemotePage(
            account, 0L, 12L,
            listOf(RemoteWatchlistChange(12L, local.id, 1L, remote))
        )

        assertEquals(1, result.conflictCount)
        assertEquals("初始研究", repository.listActive().single().note)
        assertEquals(1, repository.pending(workspaceAccount).size)
        assertEquals(12L, repository.pullCursor(account))
        val conflictCount = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_remote_conflicts WHERE account_id = ? AND entry_id = ?",
            arrayOf(account.toString(), local.id.toString())
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(1, conflictCount)
    }

    @Test fun conflictRepositoryShowsNewestSnapshotAndRejectsOtherAccounts() = runBlocking {
        val local = entry("600031")
        repository.add(local)
        val firstRemote = local.copy(note = "远端版本一", remoteRevision = 1L)
        repository.applyRemotePage(
            workspaceAccount, 0L, 30L,
            listOf(RemoteWatchlistChange(30L, local.id, 1L, firstRemote))
        )
        val secondRemote = local.copy(note = "远端版本二", remoteRevision = 2L)
        repository.applyRemotePage(
            workspaceAccount, 30L, 31L,
            listOf(RemoteWatchlistChange(31L, local.id, 2L, secondRemote))
        )

        val conflicts = repository.conflicts(workspaceAccount)
        assertEquals(1, conflicts.size)
        assertEquals(local.id, conflicts.single().entryId)
        assertEquals(2L, conflicts.single().remoteRevision)
        assertEquals("远端版本二", conflicts.single().remoteEntry.note)
        assertEquals("初始研究", conflicts.single().localEntry.note)

        try {
            repository.conflicts(UUID.randomUUID())
            fail("A different account must not inspect conflict snapshots")
        } catch (_: IllegalStateException) {
            // Conflict reads enforce the immutable workspace-account binding.
        }
    }

    @Test fun keepLocalResolutionRebasesPendingMutationsAndClearsConflict() = runBlocking {
        val local = entry("600032")
        repository.add(local)
        repository.updateNote(local.id, "本地保留的最新研究")
        val remote = local.copy(note = "另一设备的研究", remoteRevision = 4L)
        repository.applyRemotePage(
            workspaceAccount, 0L, 40L,
            listOf(RemoteWatchlistChange(40L, local.id, 4L, remote))
        )

        val conflict = repository.conflicts(workspaceAccount).single()
        repository.resolve(
            workspaceAccount, local.id, conflict.remoteRevision,
            conflict.localEntry.updatedAt, ConflictResolution.KEEP_LOCAL
        )

        assertTrue(repository.conflicts(workspaceAccount).isEmpty())
        val kept = repository.listActive().single()
        assertEquals("本地保留的最新研究", kept.note)
        assertEquals(4L, kept.remoteRevision)
        val nextMutation = repository.pending(workspaceAccount).single()
        assertEquals(4L, nextMutation.baseRemoteRevision)
        assertEquals(4L, nextMutation.entry.remoteRevision)

        val queuedBaselines = database.readableDatabase.rawQuery(
            "SELECT DISTINCT base_remote_revision FROM sync_outbox WHERE entry_id = ?",
            arrayOf(local.id.toString())
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getLong(0)
        }
        assertEquals(4L, queuedBaselines)
    }

    @Test fun acceptRemoteResolutionReplacesLocalSnapshotAndDiscardsQueuedMutations() = runBlocking {
        val local = entry("600033")
        repository.add(local)
        repository.updateNote(local.id, "本地待解决修改")
        val deletedAt = Instant.parse("2026-12-28T11:00:00Z")
        val remote = local.copy(
            note = "远端删除前的最终内容",
            updatedAt = deletedAt,
            deletedAt = deletedAt,
            remoteRevision = 5L
        )
        repository.applyRemotePage(
            workspaceAccount, 0L, 50L,
            listOf(RemoteWatchlistChange(50L, local.id, 5L, remote))
        )

        val conflict = repository.conflicts(workspaceAccount).single()
        repository.resolve(
            workspaceAccount, local.id, conflict.remoteRevision,
            conflict.localEntry.updatedAt, ConflictResolution.ACCEPT_REMOTE
        )

        assertTrue(repository.listActive().isEmpty())
        assertTrue(repository.pending(workspaceAccount).isEmpty())
        val stored = database.readableDatabase.query(
            "watchlist_entries", arrayOf("note", "deleted_at", "remote_revision"),
            "id = ?", arrayOf(local.id.toString()), null, null, null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            Triple(cursor.getString(0), cursor.getString(1), cursor.getLong(2))
        }
        assertEquals("远端删除前的最终内容", stored.first)
        assertEquals(deletedAt.toString(), stored.second)
        assertEquals(5L, stored.third)
        assertTrue(repository.conflicts(workspaceAccount).isEmpty())
    }

    @Test fun staleConflictDecisionCannotOverwriteLocalEditsMadeAfterInspection() = runBlocking {
        val local = entry("600034")
        repository.add(local)
        val remote = local.copy(note = "远端竞争版本", remoteRevision = 6L)
        repository.applyRemotePage(
            workspaceAccount, 0L, 60L,
            listOf(RemoteWatchlistChange(60L, local.id, 6L, remote))
        )
        val conflict = repository.conflicts(workspaceAccount).single()

        repository.updateNote(local.id, "用户在冲突页打开后又编辑了本地内容")
        try {
            repository.resolve(
                workspaceAccount, local.id, conflict.remoteRevision,
                conflict.localEntry.updatedAt, ConflictResolution.ACCEPT_REMOTE
            )
            fail("A stale conflict decision must not replace a newer local edit")
        } catch (_: IllegalStateException) {
            // The compare-and-set guard leaves both local data and conflict snapshot intact.
        }

        assertEquals("用户在冲突页打开后又编辑了本地内容", repository.listActive().single().note)
        assertEquals(1, repository.conflicts(workspaceAccount).size)
        assertEquals(1, repository.pending(workspaceAccount).size)
        val queuedCount = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox WHERE entry_id = ?",
            arrayOf(local.id.toString())
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(2, queuedCount)
    }

    @Test fun olderConflictRevisionCannotBeResolvedAfterANewerSnapshotArrives() = runBlocking {
        val local = entry("600035")
        repository.add(local)
        val firstRemote = local.copy(note = "远端一", remoteRevision = 1L)
        repository.applyRemotePage(
            workspaceAccount, 0L, 70L,
            listOf(RemoteWatchlistChange(70L, local.id, 1L, firstRemote))
        )
        val staleDecision = repository.conflicts(workspaceAccount).single()
        val newerRemote = local.copy(note = "远端二", remoteRevision = 2L)
        repository.applyRemotePage(
            workspaceAccount, 70L, 71L,
            listOf(RemoteWatchlistChange(71L, local.id, 2L, newerRemote))
        )

        try {
            repository.resolve(
                workspaceAccount, local.id, staleDecision.remoteRevision,
                staleDecision.localEntry.updatedAt, ConflictResolution.KEEP_LOCAL
            )
            fail("An older remote snapshot must not be used after a newer one arrives")
        } catch (_: IllegalStateException) {
            // Resolution must target the newest server revision.
        }
        assertEquals(2L, repository.conflicts(workspaceAccount).single().remoteRevision)
        assertEquals(1, repository.pending(workspaceAccount).size)
    }

    @Test fun anyRemotePageWriteFailureRollsBackEarlierRowsAndCursor() = runBlocking {
        val account = workspaceAccount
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
        val account = workspaceAccount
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
        val operation = repository.pending(workspaceAccount).single()
        repository.recordFailure(workspaceAccount, operation.operationId, "network unavailable")

        assertEquals(1, repository.pending(workspaceAccount).size)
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
        val before = repository.pending(workspaceAccount).size
        try {
            repository.add(entry())
            fail("Expected duplicate active security to be rejected")
        } catch (_: android.database.SQLException) {
            // Unique partial index rejects the duplicate; transaction must roll back.
        }
        assertEquals(before, repository.pending(workspaceAccount).size)
        assertEquals(1, repository.listActive().size)
    }

    @Test fun existingLocalWorkspaceRequiresConfirmationBeforeAccountClaim() = runBlocking {
        database.close()
        InstrumentationRegistry.getInstrumentation().targetContext
            .deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        database = WatchlistDatabase(InstrumentationRegistry.getInstrumentation().targetContext)
        repository = SqliteWatchlistRepository(database)

        val local = entry("600060")
        repository.add(local)
        assertNull(repository.boundAccountId())
        val unclaimedCount = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox WHERE account_id IS NULL", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(1, unclaimedCount)

        try {
            repository.claim(workspaceAccount, confirmedLocalDataAdoption = false)
            fail("Existing local data must not be adopted without explicit confirmation")
        } catch (_: IllegalArgumentException) {
            // No account binding or outbox ownership may be written on rejection.
        }
        assertNull(repository.boundAccountId())
        assertEquals(1, database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox WHERE account_id IS NULL", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })

        repository.claim(workspaceAccount, confirmedLocalDataAdoption = true)
        assertEquals(workspaceAccount, repository.boundAccountId())
        assertEquals(local.id, repository.pending(workspaceAccount).single().entryId)
        assertEquals(0, database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox WHERE account_id IS NULL", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })
    }

    @Test fun boundWorkspaceRejectsCrossAccountSyncAndPreservesOfflineEdits() = runBlocking {
        val local = entry("600061")
        repository.add(local)
        val operation = repository.pending(workspaceAccount).single()
        val otherAccount = UUID.randomUUID()

        try {
            repository.pending(otherAccount)
            fail("A different account must not read pending mutations")
        } catch (_: IllegalStateException) {
            // Fail closed before exposing the outbox.
        }
        try {
            repository.acknowledge(otherAccount, mapOf(operation.operationId to 1L))
            fail("A different account must not acknowledge this mutation")
        } catch (_: IllegalStateException) {
            // Fail closed before changing local revision or deleting the outbox row.
        }
        try {
            repository.applyRemotePage(otherAccount, 0L, 0L, emptyList())
            fail("A different account must not apply a remote page")
        } catch (_: IllegalStateException) {
            // Fail closed before reading or advancing the other account's cursor.
        }
        try {
            repository.recordFailure(otherAccount, operation.operationId, "wrong account")
            fail("A different account must not mutate retry state")
        } catch (_: IllegalStateException) {
            // Retry metadata is also account-scoped.
        }
        try {
            repository.claim(otherAccount, confirmedLocalDataAdoption = true)
            fail("A bound workspace cannot be reassigned to another account")
        } catch (_: IllegalStateException) {
            // Binding is immutable.
        }

        assertEquals(operation.operationId, repository.pending(workspaceAccount).single().operationId)
        repository.updateNote(local.id, "退出登录期间的离线修改")
        assertEquals("退出登录期间的离线修改", repository.listActive().single().note)
        // The oldest mutation remains at the head until its predecessor is acknowledged.
        assertEquals(operation.operationId, repository.pending(workspaceAccount).single().operationId)

        database.close()
        database = WatchlistDatabase(InstrumentationRegistry.getInstrumentation().targetContext)
        repository = SqliteWatchlistRepository(database)
        assertEquals(workspaceAccount, repository.boundAccountId())
        assertEquals("退出登录期间的离线修改", repository.listActive().single().note)
        assertEquals(operation.operationId, repository.pending(workspaceAccount).single().operationId)
    }


    private fun assertLegacyDatabaseMigrates(version: Int) = runBlocking {
        require(version in 1..3)
        database.close()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        val legacy = context.openOrCreateDatabase(
            WatchlistDatabase.DATABASE_NAME, android.content.Context.MODE_PRIVATE, null
        )
        legacy.execSQL("""CREATE TABLE watchlist_entries (
            id TEXT PRIMARY KEY NOT NULL, security_id TEXT NOT NULL, symbol TEXT NOT NULL,
            security_name TEXT NOT NULL, exchange_code TEXT NOT NULL, board TEXT,
            note TEXT NOT NULL, sort_order INTEGER NOT NULL, created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL, deleted_at TEXT, remote_revision INTEGER
        )""".trimIndent())
        legacy.execSQL("""CREATE TABLE sync_outbox (
            operation_id TEXT PRIMARY KEY NOT NULL, entry_id TEXT NOT NULL,
            operation_type TEXT NOT NULL, base_remote_revision INTEGER, payload TEXT NOT NULL,
            created_at TEXT NOT NULL, attempt_count INTEGER NOT NULL DEFAULT 0, last_error TEXT
        )""".trimIndent())
        if (version >= 2) {
            legacy.execSQL("CREATE TABLE sync_state (state_key TEXT PRIMARY KEY NOT NULL, long_value INTEGER NOT NULL)")
        }
        if (version >= 3) {
            legacy.execSQL("""CREATE TABLE sync_remote_conflicts (
                account_id TEXT NOT NULL, entry_id TEXT NOT NULL, remote_revision INTEGER NOT NULL,
                change_id INTEGER NOT NULL, remote_entry_json TEXT NOT NULL, received_at TEXT NOT NULL,
                PRIMARY KEY(account_id, entry_id, remote_revision)
            )""".trimIndent())
        }

        val locals = listOf(entry("60006$version"), entry("60007$version"))
        val operationIds = locals.associate { it.id to UUID.randomUUID() }
        locals.forEach { local ->
            legacy.insertOrThrow("watchlist_entries", null, ContentValues().apply {
                put("id", local.id.toString())
                put("security_id", local.security.id.value)
                put("symbol", local.security.symbol)
                put("security_name", local.security.name)
                put("exchange_code", local.security.exchange.name)
                putNull("board")
                put("note", local.note)
                put("sort_order", local.sortOrder)
                put("created_at", local.createdAt.toString())
                put("updated_at", local.updatedAt.toString())
                putNull("deleted_at")
                putNull("remote_revision")
            })
            val operationId = requireNotNull(operationIds[local.id])
            legacy.insertOrThrow("sync_outbox", null, ContentValues().apply {
                put("operation_id", operationId.toString())
                put("entry_id", local.id.toString())
                put("operation_type", "UPSERT")
                putNull("base_remote_revision")
                put("payload", JSONObject().apply {
                    put("id", local.id.toString())
                    put("securityId", local.security.id.value)
                    put("symbol", local.security.symbol)
                    put("securityName", local.security.name)
                    put("exchange", local.security.exchange.name)
                    put("board", local.security.board)
                    put("note", local.note)
                    put("sortOrder", local.sortOrder)
                    put("createdAt", local.createdAt.toString())
                    put("updatedAt", local.updatedAt.toString())
                    put("deletedAt", local.deletedAt?.toString())
                    put("remoteRevision", local.remoteRevision)
                }.toString())
                put("created_at", local.createdAt.toString())
                put("attempt_count", 0)
                putNull("last_error")
            })
        }
        legacy.execSQL("PRAGMA user_version = $version")
        legacy.close()

        database = WatchlistDatabase(context)
        repository = SqliteWatchlistRepository(database)
        assertEquals(WatchlistDatabase.DATABASE_VERSION, database.readableDatabase.version)
        assertNull(repository.boundAccountId())
        assertEquals(locals.map { it.id }.toSet(), repository.listActive().map { it.id }.toSet())
        locals.forEach { local ->
            val migratedOperation = database.readableDatabase.rawQuery(
                "SELECT operation_id FROM sync_outbox WHERE entry_id = ?",
                arrayOf(local.id.toString())
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                UUID.fromString(cursor.getString(0))
            }
            assertEquals(operationIds[local.id], migratedOperation)
        }
        val unclaimed = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox WHERE account_id IS NULL", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(2, unclaimed)

        val requiredTables = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ('sync_state', 'sync_remote_conflicts', 'workspace_state')",
            null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(3, requiredTables)
        val accountIndex = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'index_sync_outbox_account_created'",
            null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(1, accountIndex)
        val activeSecurityIndex = database.readableDatabase.rawQuery(
            "PRAGMA index_list('watchlist_entries')", null
        ).use { cursor ->
            var foundUniqueIndex = false
            while (cursor.moveToNext()) {
                if (cursor.getString(cursor.getColumnIndexOrThrow("name")) == "index_watchlist_active_security") {
                    foundUniqueIndex = cursor.getInt(cursor.getColumnIndexOrThrow("unique")) == 1
                }
            }
            foundUniqueIndex
        }
        assertTrue("v4 migration must create the unique active-security index", activeSecurityIndex)

        repository.claim(workspaceAccount, confirmedLocalDataAdoption = true)
        val owned = database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox WHERE account_id = ?",
            arrayOf(workspaceAccount.toString())
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) }
        assertEquals(2, owned)
        assertEquals(operationIds.values.toSet(), repository.pending(workspaceAccount).map { it.operationId }.toSet())
    }

    @Test fun failedVersionThreeMigrationRollsBackSchemaAndPreservesLegacyRows() {
        database.close()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        val legacy = context.openOrCreateDatabase(
            WatchlistDatabase.DATABASE_NAME, android.content.Context.MODE_PRIVATE, null
        )
        legacy.execSQL("""CREATE TABLE watchlist_entries (
            id TEXT PRIMARY KEY NOT NULL, security_id TEXT NOT NULL, symbol TEXT NOT NULL,
            security_name TEXT NOT NULL, exchange_code TEXT NOT NULL, board TEXT,
            note TEXT NOT NULL, sort_order INTEGER NOT NULL, created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL, deleted_at TEXT, remote_revision INTEGER
        )""".trimIndent())
        legacy.execSQL("""CREATE TABLE sync_outbox (
            operation_id TEXT PRIMARY KEY NOT NULL, entry_id TEXT NOT NULL,
            operation_type TEXT NOT NULL, base_remote_revision INTEGER, payload TEXT NOT NULL,
            created_at TEXT NOT NULL, attempt_count INTEGER NOT NULL DEFAULT 0, last_error TEXT
        )""".trimIndent())
        legacy.execSQL("CREATE TABLE sync_state (state_key TEXT PRIMARY KEY NOT NULL, long_value INTEGER NOT NULL)")
        legacy.execSQL("""CREATE TABLE sync_remote_conflicts (
            account_id TEXT NOT NULL, entry_id TEXT NOT NULL, remote_revision INTEGER NOT NULL,
            change_id INTEGER NOT NULL, remote_entry_json TEXT NOT NULL, received_at TEXT NOT NULL,
            PRIMARY KEY(account_id, entry_id, remote_revision)
        )""".trimIndent())
        // Deliberately malformed pre-existing table: the v3 -> v4 migration's
        // INSERT into workspace_state must fail after ALTER TABLE adds account_id.
        legacy.execSQL("CREATE TABLE workspace_state (singleton_id INTEGER PRIMARY KEY NOT NULL)")
        val local = entry("600073")
        val operationId = UUID.randomUUID()
        legacy.insertOrThrow("watchlist_entries", null, ContentValues().apply {
            put("id", local.id.toString())
            put("security_id", local.security.id.value)
            put("symbol", local.security.symbol)
            put("security_name", local.security.name)
            put("exchange_code", local.security.exchange.name)
            putNull("board")
            put("note", local.note)
            put("sort_order", local.sortOrder)
            put("created_at", local.createdAt.toString())
            put("updated_at", local.updatedAt.toString())
            putNull("deleted_at")
            putNull("remote_revision")
        })
        legacy.insertOrThrow("sync_outbox", null, ContentValues().apply {
            put("operation_id", operationId.toString())
            put("entry_id", local.id.toString())
            put("operation_type", "UPSERT")
            putNull("base_remote_revision")
            put("payload", "{}")
            put("created_at", local.createdAt.toString())
            put("attempt_count", 0)
            putNull("last_error")
        })
        legacy.execSQL("PRAGMA user_version = 3")
        legacy.close()

        val failingHelper = WatchlistDatabase(context)
        try {
            failingHelper.writableDatabase
            fail("Expected the deliberately malformed workspace_state table to abort migration")
        } catch (_: android.database.SQLException) {
            // SQLiteOpenHelper must roll back the entire onUpgrade transaction.
        } finally {
            failingHelper.close()
        }

        val preserved = context.openOrCreateDatabase(
            WatchlistDatabase.DATABASE_NAME, android.content.Context.MODE_PRIVATE, null
        )
        assertEquals(3, preserved.version)
        val columns = preserved.rawQuery("PRAGMA table_info(sync_outbox)", null).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }
        assertFalse(columns.contains("account_id"))
        assertEquals(1, preserved.rawQuery(
            "SELECT COUNT(*) FROM watchlist_entries WHERE id = ?", arrayOf(local.id.toString())
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })
        assertEquals(operationId.toString(), preserved.rawQuery(
            "SELECT operation_id FROM sync_outbox WHERE entry_id = ?", arrayOf(local.id.toString())
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getString(0) })
        preserved.close()
    }

    @Test fun duplicateActiveSecuritiesAbortVersionThreeMigrationAndPreserveLegacyData() {
        database.close()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(WatchlistDatabase.DATABASE_NAME)
        val legacy = context.openOrCreateDatabase(
            WatchlistDatabase.DATABASE_NAME, android.content.Context.MODE_PRIVATE, null
        )
        legacy.execSQL("""CREATE TABLE watchlist_entries (
            id TEXT PRIMARY KEY NOT NULL, security_id TEXT NOT NULL, symbol TEXT NOT NULL,
            security_name TEXT NOT NULL, exchange_code TEXT NOT NULL, board TEXT,
            note TEXT NOT NULL, sort_order INTEGER NOT NULL, created_at TEXT NOT NULL,
            updated_at TEXT NOT NULL, deleted_at TEXT, remote_revision INTEGER
        )""".trimIndent())
        legacy.execSQL("""CREATE TABLE sync_outbox (
            operation_id TEXT PRIMARY KEY NOT NULL, entry_id TEXT NOT NULL,
            operation_type TEXT NOT NULL, base_remote_revision INTEGER, payload TEXT NOT NULL,
            created_at TEXT NOT NULL, attempt_count INTEGER NOT NULL DEFAULT 0, last_error TEXT
        )""".trimIndent())
        legacy.execSQL("CREATE TABLE sync_state (state_key TEXT PRIMARY KEY NOT NULL, long_value INTEGER NOT NULL)")
        legacy.execSQL("""CREATE TABLE sync_remote_conflicts (
            account_id TEXT NOT NULL, entry_id TEXT NOT NULL, remote_revision INTEGER NOT NULL,
            change_id INTEGER NOT NULL, remote_entry_json TEXT NOT NULL, received_at TEXT NOT NULL,
            PRIMARY KEY(account_id, entry_id, remote_revision)
        )""".trimIndent())

        val first = entry("600080")
        val second = entry("600081").copy(security = first.security)
        val locals = listOf(first, second)
        val operationIds = locals.associate { it.id to UUID.randomUUID() }
        locals.forEach { local ->
            legacy.insertOrThrow("watchlist_entries", null, ContentValues().apply {
                put("id", local.id.toString())
                put("security_id", local.security.id.value)
                put("symbol", local.security.symbol)
                put("security_name", local.security.name)
                put("exchange_code", local.security.exchange.name)
                putNull("board")
                put("note", local.note)
                put("sort_order", local.sortOrder)
                put("created_at", local.createdAt.toString())
                put("updated_at", local.updatedAt.toString())
                putNull("deleted_at")
                putNull("remote_revision")
            })
            legacy.insertOrThrow("sync_outbox", null, ContentValues().apply {
                put("operation_id", requireNotNull(operationIds[local.id]).toString())
                put("entry_id", local.id.toString())
                put("operation_type", "UPSERT")
                putNull("base_remote_revision")
                put("payload", "{}")
                put("created_at", local.createdAt.toString())
                put("attempt_count", 0)
                putNull("last_error")
            })
        }
        legacy.execSQL("PRAGMA user_version = 3")
        legacy.close()

        val failingHelper = WatchlistDatabase(context)
        try {
            failingHelper.writableDatabase
            fail("A duplicate active security must abort creation of the v4 unique index")
        } catch (_: android.database.SQLException) {
            // The whole v3 -> v4 migration must roll back, including account_id and indexes.
        } finally {
            failingHelper.close()
        }

        val preserved = context.openOrCreateDatabase(
            WatchlistDatabase.DATABASE_NAME, android.content.Context.MODE_PRIVATE, null
        )
        assertEquals(3, preserved.version)
        val columns = preserved.rawQuery("PRAGMA table_info(sync_outbox)", null).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name")))
            }
        }
        assertFalse("failed migration must roll back account_id", columns.contains("account_id"))
        assertEquals(2, preserved.rawQuery(
            "SELECT COUNT(*) FROM watchlist_entries", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })
        assertEquals(2, preserved.rawQuery(
            "SELECT COUNT(*) FROM sync_outbox", null
        ).use { cursor -> assertTrue(cursor.moveToFirst()); cursor.getInt(0) })
        val preservedOperationIds = preserved.rawQuery(
            "SELECT operation_id FROM sync_outbox ORDER BY operation_id", null
        ).use { cursor ->
            buildSet {
                while (cursor.moveToNext()) add(UUID.fromString(cursor.getString(0)))
            }
        }
        assertEquals(operationIds.values.toSet(), preservedOperationIds)
        preserved.close()
    }

    @Test fun corruptionCallbackPreservesDatabaseAndWalSidecarsAndBlocksBothOpenPaths(): Unit = runBlocking {
        resetToUnboundWorkspace()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        repository.add(entry("600090"))
        val openDatabase = database.writableDatabase
        val mainFile = context.getDatabasePath(WatchlistDatabase.DATABASE_NAME)
        val sidecars = listOf("-wal", "-shm").map { suffix -> File(mainFile.path + suffix) }
            .filter { it.exists() }
        assertTrue("test must create the main database file", mainFile.exists())
        assertTrue("WAL mode should produce at least one sidecar while the database is open", sidecars.isNotEmpty())
        val sources = listOf(mainFile) + sidecars
        val originalBytes = sources.associate { it.name to it.readBytes() }

        database.corruptionGuard.onCorruption(openDatabase)

        val incidentDirectory = requireNotNull(database.corruptionGuard.lastIncidentDirectory)
        sources.forEach { source ->
            val preserved = File(incidentDirectory, source.name)
            assertTrue("missing preserved file ${source.name}", preserved.exists())
            assertArrayEquals(originalBytes.getValue(source.name), preserved.readBytes())
        }
        assertTrue(WatchlistDatabaseCorruptionGuard.markerFile(
            context, WatchlistDatabase.DATABASE_NAME
        ).exists())
        assertThrows(IllegalStateException::class.java) { database.writableDatabase }
        assertThrows(IllegalStateException::class.java) { database.readableDatabase }

        val recreatedHelper = WatchlistDatabase(context)
        try {
            assertThrows(IllegalStateException::class.java) { recreatedHelper.readableDatabase }
            assertThrows(IllegalStateException::class.java) { recreatedHelper.writableDatabase }
        } finally {
            recreatedHelper.close()
        }
        Unit
    }

    @Test fun corruptionDiscoveredDuringOpenHandleOperationQuarantinesDatabase(): Unit = runBlocking {
        resetToUnboundWorkspace()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val openDatabase = database.writableDatabase
        openDatabase.execSQL("CREATE TABLE corruption_probe (id INTEGER PRIMARY KEY, payload TEXT NOT NULL)")
        repeat(200) { index ->
            openDatabase.execSQL(
                "INSERT INTO corruption_probe (payload) VALUES (?)",
                arrayOf("payload-$index-" + "x".repeat(128))
            )
        }
        openDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        openDatabase.execSQL("PRAGMA shrink_memory")

        val pageSize = openDatabase.rawQuery("PRAGMA page_size", null).use {
            assertTrue(it.moveToFirst())
            it.getInt(0)
        }
        val rootPage = openDatabase.rawQuery(
            "SELECT rootpage FROM sqlite_master WHERE type='table' AND name='corruption_probe'",
            null
        ).use {
            assertTrue(it.moveToFirst())
            it.getInt(0)
        }
        assertTrue("probe table must occupy a real database page", rootPage > 1)
        val mainFile = context.getDatabasePath(WatchlistDatabase.DATABASE_NAME)
        RandomAccessFile(mainFile, "rw").use { file ->
            file.seek((rootPage.toLong() - 1L) * pageSize)
            file.write(0x5a)
            file.fd.sync()
        }
        val damagedBytes = mainFile.readBytes()
        openDatabase.execSQL("PRAGMA shrink_memory")

        assertThrows(android.database.sqlite.SQLiteDatabaseCorruptException::class.java) {
            openDatabase.rawQuery("SELECT COUNT(*) FROM corruption_probe", null).use {
                assertTrue(it.moveToFirst())
            }
        }
        assertTrue(
            "operation-time SQLite corruption must persist the incident marker",
            WatchlistDatabaseCorruptionGuard.markerFile(
                context, WatchlistDatabase.DATABASE_NAME
            ).exists()
        )
        val incidentRoot = WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(
            context, WatchlistDatabase.DATABASE_NAME
        )
        val incident = requireNotNull(incidentRoot.listFiles()?.singleOrNull())
        val preserved = File(incident, mainFile.name)
        assertTrue("the database must be preserved during operation-time corruption", preserved.isFile)
        assertArrayEquals(damagedBytes, preserved.readBytes())

        val reopenedHelper = WatchlistDatabase(context)
        try {
            assertThrows(IllegalStateException::class.java) { reopenedHelper.readableDatabase }
        } finally {
            reopenedHelper.close()
        }
    }

    @Test fun realCorruptDatabaseHeaderTriggersHandlerAndPreservesOriginalFile(): Unit = runBlocking {
        resetToUnboundWorkspace()
        repository.add(entry("600092"))
        database.close()

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mainFile = context.getDatabasePath(WatchlistDatabase.DATABASE_NAME)
        val corruptOriginal = mainFile.readBytes()
        assertTrue(corruptOriginal.size > 100)

        // Damage the SQLite header on disk, then let SQLite itself discover the corruption.
        RandomAccessFile(mainFile, "rw").use { file ->
            file.seek(0)
            file.write(ByteArray(16) { 0x5a })
            file.fd.sync()
        }
        val damagedBytes = mainFile.readBytes()
        assertFalse(corruptOriginal.contentEquals(damagedBytes))

        val reopenedHelper = WatchlistDatabase(context)
        try {
            assertThrows(android.database.sqlite.SQLiteDatabaseCorruptException::class.java) {
                reopenedHelper.writableDatabase
            }
            assertTrue(
                "SQLite's real corruption callback must persist the incident marker",
                WatchlistDatabaseCorruptionGuard.markerFile(
                    context, WatchlistDatabase.DATABASE_NAME
                ).exists()
            )
            val incidentRoot = WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(
                context, WatchlistDatabase.DATABASE_NAME
            )
            val incident = requireNotNull(incidentRoot.listFiles()?.singleOrNull())
            val preserved = File(incident, mainFile.name)
            assertTrue("the damaged original database must be preserved", preserved.isFile)
            assertArrayEquals(damagedBytes, preserved.readBytes())
        } finally {
            reopenedHelper.close()
        }

        val afterRestartHelper = WatchlistDatabase(context)
        try {
            assertThrows(IllegalStateException::class.java) {
                afterRestartHelper.readableDatabase
            }
        } finally {
            afterRestartHelper.close()
        }
    }

    @Test fun failedCorruptionPreservationStillLeavesDatabaseQuarantined(): Unit = runBlocking {
        resetToUnboundWorkspace()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        repository.add(entry("600091"))
        val openDatabase = database.writableDatabase
        val blocker = File(context.cacheDir, "not-a-directory-corruption-test")
        blocker.deleteRecursively()
        blocker.writeText("block")
        val failingGuard = WatchlistDatabaseCorruptionGuard(
            context, WatchlistDatabase.DATABASE_NAME, incidentRoot = blocker
        )

        failingGuard.onCorruption(openDatabase)

        assertTrue(failingGuard.isQuarantined())
        assertTrue(WatchlistDatabaseCorruptionGuard.markerFile(
            context, WatchlistDatabase.DATABASE_NAME
        ).exists())
        assertTrue("the original database must remain in place after preservation failure",
            context.getDatabasePath(WatchlistDatabase.DATABASE_NAME).exists())
        assertThrows(IllegalStateException::class.java) { database.readableDatabase }
        blocker.delete()
    }

    @Test fun versionOneDatabaseMigratesPreservingLocalDataAndOutbox() {
        assertLegacyDatabaseMigrates(1)
    }

    @Test fun versionTwoDatabaseMigratesPreservingLocalDataAndOutbox() {
        assertLegacyDatabaseMigrates(2)
    }

    @Test fun versionThreeDatabaseMigratesPreservingLocalDataAndOutbox() {
        assertLegacyDatabaseMigrates(3)
    }


}
