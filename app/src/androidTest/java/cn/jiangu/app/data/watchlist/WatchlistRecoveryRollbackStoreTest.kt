package cn.jiangu.app.data.watchlist

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WatchlistRecoveryRollbackStoreTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun databaseName() = "rollback-test-${UUID.randomUUID()}.db"
    private fun incidentId() = UUID.randomUUID().toString()

    private fun writeMarker(databaseName: String, incidentId: String, status: String = "recovery_in_progress") {
        val marker = WatchlistDatabaseCorruptionGuard.markerFile(context, databaseName)
        marker.parentFile?.mkdirs()
        marker.writeText(
            JSONObject()
                .put("incidentId", incidentId)
                .put("createdAt", "2026-12-31T00:00:00Z")
                .put("status", status)
                .toString()
        )
    }

    private fun cleanup(databaseName: String, incidentId: String) {
        WatchlistDatabaseCorruptionGuard.markerFile(context, databaseName).delete()
        val database = context.getDatabasePath(databaseName)
        listOf(database, File("${database.path}-wal"), File("${database.path}-shm"), File("${database.path}-journal"))
            .forEach { it.delete() }
        File(context.noBackupFilesDir, "database-recovery-rollbacks/$databaseName/$incidentId")
            .deleteRecursively()
        File(context.noBackupFilesDir, "database-recovery-rollbacks/$databaseName/.$incidentId.tmp")
            .deleteRecursively()
    }

    @Test fun captureRejectsDatabasePathTraversal() {
        assertThrows(IllegalArgumentException::class.java) {
            WatchlistRecoveryRollbackStore.capture(context, "../outside.db", UUID.randomUUID().toString())
        }
    }

    @Test fun captureCopiesMainDatabaseAndAllPresentSidecarsWithoutChangingSources() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            val originals = mapOf(
                name to byteArrayOf(1, 2, 3, 4, 5),
                "$name-wal" to byteArrayOf(6, 7, 8),
                "$name-shm" to byteArrayOf(9, 10),
                "$name-journal" to byteArrayOf(11, 12, 13)
            )
            originals.forEach { (fileName, bytes) -> File(source.parentFile, fileName).writeBytes(bytes) }
            writeMarker(name, incident)

            val rollback = WatchlistRecoveryRollbackStore.capture(context, name, incident)

            assertEquals(4, rollback.fileCount)
            assertEquals(4, WatchlistRecoveryRollbackStore.verify(context, name, rollback))
            originals.forEach { (fileName, bytes) ->
                assertTrue(File(source.parentFile, fileName).isFile)
                assertTrue(File(rollback.directory, fileName).isFile)
                assertTrue(File(source.parentFile, fileName).readBytes().contentEquals(bytes))
                assertTrue(File(rollback.directory, fileName).readBytes().contentEquals(bytes))
            }
            assertTrue(File(rollback.directory, "manifest.json").isFile)
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun verifierRejectsTamperedRollbackFileAndKeepsLiveSourceUntouched() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            val original = byteArrayOf(20, 21, 22, 23)
            source.writeBytes(original)
            writeMarker(name, incident)
            val rollback = WatchlistRecoveryRollbackStore.capture(context, name, incident)

            File(rollback.directory, name).writeBytes(byteArrayOf(20, 21, 99, 23))
            assertThrows(IllegalArgumentException::class.java) {
                WatchlistRecoveryRollbackStore.verify(context, name, rollback)
            }
            assertTrue(source.isFile)
            assertTrue(source.readBytes().contentEquals(original))
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun captureRejectsIncidentThatIsNotInRecoveryProgress() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            source.writeBytes(byteArrayOf(41, 42, 43))
            writeMarker(name, incident, status = "preserved")
            assertThrows(IllegalStateException::class.java) {
                WatchlistRecoveryRollbackStore.capture(context, name, incident)
            }
            assertTrue(source.readBytes().contentEquals(byteArrayOf(41, 42, 43)))
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun captureRequiresMainDatabaseAndRefusesToOverwriteExistingRollback() {
        val name = databaseName()
        val incident = incidentId()
        try {
            writeMarker(name, incident)
            assertThrows(IllegalStateException::class.java) {
                WatchlistRecoveryRollbackStore.capture(context, name, incident)
            }

            val source = context.getDatabasePath(name)
            source.parentFile?.mkdirs()
            source.writeBytes(byteArrayOf(31, 32, 33))
            val rollback = WatchlistRecoveryRollbackStore.capture(context, name, incident)
            assertThrows(IllegalStateException::class.java) {
                WatchlistRecoveryRollbackStore.capture(context, name, incident)
            }
            assertTrue(source.readBytes().contentEquals(byteArrayOf(31, 32, 33)))
            assertEquals(1, WatchlistRecoveryRollbackStore.verify(context, name, rollback))
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun rollbackBindingSurvivesGuardRecreationAndVerifiesFromMarkerDigest() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            source.writeBytes(byteArrayOf(51, 52, 53, 54))
            writeMarker(name, incident)
            val captured = WatchlistRecoveryRollbackStore.capture(context, name, incident)

            val firstGuard = WatchlistDatabaseCorruptionGuard(context, name)
            val binding = firstGuard.bindRollbackCopy(
                incidentId = incident,
                directory = captured.directory,
                fileCount = captured.fileCount,
                manifestSha256 = captured.manifestSha256
            )
            assertEquals(incident, binding.incidentId)
            assertEquals(name, binding.databaseName)
            assertEquals(captured.manifestSha256, binding.manifestSha256)

            // A fresh guard/store instance models process recreation: digest comes from marker.
            val reloaded = WatchlistRecoveryRollbackStore.loadAndVerifyBound(context, name)
            assertEquals(captured.directory.canonicalFile, reloaded.directory.canonicalFile)
            assertEquals(captured.manifestSha256, reloaded.manifestSha256)
            assertEquals(1, reloaded.fileCount)
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun markerBoundRollbackDigestRejectsTamperingAfterProcessRecreation() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            source.writeBytes(byteArrayOf(61, 62, 63, 64))
            writeMarker(name, incident)
            val captured = WatchlistRecoveryRollbackStore.capture(context, name, incident)
            WatchlistDatabaseCorruptionGuard(context, name).bindRollbackCopy(
                incidentId = incident,
                directory = captured.directory,
                fileCount = captured.fileCount,
                manifestSha256 = captured.manifestSha256
            )

            File(captured.directory, name).writeBytes(byteArrayOf(61, 62, 99, 64))
            assertThrows(IllegalArgumentException::class.java) {
                WatchlistRecoveryRollbackStore.loadAndVerifyBound(context, name)
            }
            assertTrue(source.readBytes().contentEquals(byteArrayOf(61, 62, 63, 64)))
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun rollbackBindingRejectsWrongIncidentAndCannotBeOverwritten() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            source.writeBytes(byteArrayOf(71, 72, 73))
            writeMarker(name, incident)
            val captured = WatchlistRecoveryRollbackStore.capture(context, name, incident)
            val guard = WatchlistDatabaseCorruptionGuard(context, name)

            assertThrows(IllegalStateException::class.java) {
                guard.bindRollbackCopy(
                    incidentId = UUID.randomUUID().toString(),
                    directory = captured.directory,
                    fileCount = captured.fileCount,
                    manifestSha256 = captured.manifestSha256
                )
            }
            guard.bindRollbackCopy(
                incidentId = incident,
                directory = captured.directory,
                fileCount = captured.fileCount,
                manifestSha256 = captured.manifestSha256
            )
            assertThrows(IllegalStateException::class.java) {
                guard.bindRollbackCopy(
                    incidentId = incident,
                    directory = captured.directory,
                    fileCount = captured.fileCount,
                    manifestSha256 = captured.manifestSha256
                )
            }
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun unboundPublishedRollbackIsAdoptedAfterProcessRecreationAndThenBound() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            val original = byteArrayOf(81, 82, 83, 84, 85)
            source.writeBytes(original)
            writeMarker(name, incident)

            // Simulates process death after atomic directory publication but before marker bind.
            val capturedBeforeDeath = WatchlistRecoveryRollbackStore.capture(context, name, incident)
            assertTrue(WatchlistDatabaseCorruptionGuard(context, name).readRollbackBinding() == null)

            val adoptedAfterRestart = WatchlistRecoveryRollbackStore.loadAndVerifyUnboundCapture(
                context, name, incident
            )
            assertEquals(capturedBeforeDeath.manifestSha256, adoptedAfterRestart.manifestSha256)
            assertEquals(capturedBeforeDeath.fileCount, adoptedAfterRestart.fileCount)
            assertTrue(source.readBytes().contentEquals(original))

            val binding = WatchlistDatabaseCorruptionGuard(context, name).bindRollbackCopy(
                incident, adoptedAfterRestart.directory, adoptedAfterRestart.fileCount,
                adoptedAfterRestart.manifestSha256
            )
            assertEquals(incident, binding.incidentId)
            assertEquals(
                adoptedAfterRestart.manifestSha256,
                WatchlistRecoveryRollbackStore.loadAndVerifyBound(context, name).manifestSha256
            )
        } finally {
            cleanup(name, incident)
        }
    }

    @Test fun unboundRollbackAdoptionRejectsLiveSourceChangedAfterCapture() {
        val name = databaseName()
        val incident = incidentId()
        val source = context.getDatabasePath(name)
        try {
            source.parentFile?.mkdirs()
            source.writeBytes(byteArrayOf(91, 92, 93))
            writeMarker(name, incident)
            WatchlistRecoveryRollbackStore.capture(context, name, incident)

            // Without a marker digest, the orphan manifest alone is not a trust anchor.
            source.writeBytes(byteArrayOf(91, 92, 99))
            assertThrows(IllegalArgumentException::class.java) {
                WatchlistRecoveryRollbackStore.loadAndVerifyUnboundCapture(context, name, incident)
            }
            assertTrue(WatchlistDatabaseCorruptionGuard(context, name).readRollbackBinding() == null)
        } finally {
            cleanup(name, incident)
        }
    }

}
