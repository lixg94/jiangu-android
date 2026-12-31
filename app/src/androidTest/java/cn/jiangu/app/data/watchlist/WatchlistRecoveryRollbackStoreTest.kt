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
}
