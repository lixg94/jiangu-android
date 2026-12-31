package cn.jiangu.app.data.watchlist

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WatchlistRecoveryPromotionCoordinatorTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private data class Prepared(
        val databaseName: String,
        val incidentId: String,
        val preview: WatchlistRecoveryBackupPreview,
        val confirmedJson: String,
        val stageName: String,
        val rollbackDirectory: File
    )

    private fun backupJson(note: String): String {
        val entry = JSONObject()
            .put("id", "11111111-1111-4111-8111-111111111111")
            .put("securityId", "SSE:600000")
            .put("symbol", "600000")
            .put("securityName", "浦发银行")
            .put("exchange", "SSE")
            .put("board", JSONObject.NULL)
            .put("note", note)
            .put("sortOrder", 3)
            .put("createdAt", "2026-12-28T10:00:00Z")
            .put("updatedAt", "2026-12-29T10:00:00Z")
        return JSONObject()
            .put("format", WatchlistBackupCodec.FORMAT)
            .put("formatVersion", WatchlistBackupCodec.FORMAT_VERSION)
            .put("createdAt", "2026-12-30T09:00:00Z")
            .put("entries", JSONArray().put(entry))
            .toString()
    }

    private fun removeDatabaseFiles(name: String) {
        val file = context.getDatabasePath(name)
        listOf(file, File("${file.path}-wal"), File("${file.path}-shm"), File("${file.path}-journal"))
            .forEach { it.delete() }
    }

    private fun prepare(): Prepared {
        val databaseName = "recovery-coordinator-${UUID.randomUUID()}.db"
        val incidentId = UUID.randomUUID().toString()
        val stageName = "recovery-${incidentId}.recovery-staging.db"
        val oldJson = backupJson("原有数据")
        val confirmedJson = backupJson("备份恢复数据")
        val oldBackup = WatchlistBackupCodec.parse(oldJson)
        val preview = WatchlistRecoveryBackupPreviewer.create(confirmedJson)
        val official = context.getDatabasePath(databaseName)

        // Seed a distinct, valid live database before capturing its rollback anchor.
        val oldStageName = "old-${UUID.randomUUID()}.recovery-staging.db"
        val oldStage = WatchlistRecoveryDatabase.stage(context, oldStageName, oldBackup)
        oldStage.file.copyTo(official)

        val marker = WatchlistDatabaseCorruptionGuard.markerFile(context, databaseName)
        marker.parentFile?.mkdirs()
        marker.writeText(
            JSONObject()
                .put("incidentId", incidentId)
                .put("createdAt", "2026-12-31T00:00:00Z")
                .put("status", "recovery_in_progress")
                .toString()
        )

        val guard = WatchlistDatabaseCorruptionGuard(context, databaseName)
        val rollback = WatchlistRecoveryRollbackStore.capture(context, databaseName, incidentId)
        guard.bindRollbackCopy(
            incidentId, rollback.directory, rollback.fileCount, rollback.manifestSha256
        )

        val staged = WatchlistRecoveryDatabase.stage(
            context, stageName, preview.validatedBackup
        )
        guard.bindStagingDatabase(
            incidentId = incidentId,
            stagingFileName = stageName,
            entryCount = staged.entryCount,
            databaseSha256 = staged.sha256,
            backupSha256 = preview.contentSha256
        )
        removeDatabaseFiles(oldStageName)
        return Prepared(
            databaseName, incidentId, preview, confirmedJson, stageName, rollback.directory
        )
    }

    private fun cleanup(prepared: Prepared) {
        WatchlistDatabaseCorruptionGuard.markerFile(context, prepared.databaseName).delete()
        removeDatabaseFiles(prepared.databaseName)
        removeDatabaseFiles(prepared.stageName)
        prepared.rollbackDirectory.deleteRecursively()
        val rollbackRoot = File(
            context.noBackupFilesDir,
            "database-recovery-rollbacks/${prepared.databaseName}"
        )
        rollbackRoot.deleteRecursively()
        val markerRoot = WatchlistDatabaseCorruptionGuard.markerFile(context, prepared.databaseName).parentFile
        markerRoot?.listFiles()
            ?.filter { it.name.startsWith("${prepared.databaseName}.recovery-completion-") }
            ?.forEach { it.delete() }
        val official = context.getDatabasePath(prepared.databaseName)
        File("${official.parent}/.${prepared.databaseName}.${prepared.incidentId}.promotion.tmp").delete()
    }

    @Test fun coordinatorAtomicallyPromotesVerifiedStageAndRetiresMarker() {
        val prepared = prepare()
        try {
            val official = context.getDatabasePath(prepared.databaseName)
            File("${official.path}-wal").writeText("stale wal must be removed")
            val completion = WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery(
                context,
                prepared.databaseName,
                prepared.incidentId,
                prepared.preview,
                prepared.confirmedJson
            )
            assertEquals(prepared.incidentId, completion.incidentId)
            assertEquals(prepared.preview.contentSha256, completion.backupSha256)
            assertEquals(prepared.preview.entryCount, completion.entryCount)
            assertTrue(official.isFile)
            assertFalse(File("${official.path}-wal").exists())
            assertFalse(File("${official.path}-shm").exists())
            assertFalse(File("${official.path}-journal").exists())
            assertTrue(
                WatchlistRecoveryDatabase.verifyPromotedDatabase(
                    context,
                    prepared.databaseName,
                    completion.databaseSha256,
                    prepared.preview.validatedBackup
                ).file.isFile
            )
            assertTrue(
                WatchlistDatabaseCorruptionGuard(context, prepared.databaseName)
                    .readIncidentStatus() == null
            )
        } finally {
            cleanup(prepared)
        }
    }

    @Test fun coordinatorIsIdempotentAfterMarkerRetirement() {
        val prepared = prepare()
        try {
            val first = WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery(
                context, prepared.databaseName, prepared.incidentId,
                prepared.preview, prepared.confirmedJson
            )
            val second = WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery(
                context, prepared.databaseName, prepared.incidentId,
                prepared.preview, prepared.confirmedJson
            )
            assertEquals(first, second)
            assertTrue(
                WatchlistDatabaseCorruptionGuard(context, prepared.databaseName)
                    .readIncidentStatus() == null
            )
        } finally {
            cleanup(prepared)
        }
    }

    @Test fun changedStageFailsClosedAndKeepsLiveDatabaseAndRollbackCopy() {
        val prepared = prepare()
        try {
            val official = context.getDatabasePath(prepared.databaseName)
            val originalDigest = official.inputStream().use { input ->
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            val stage = context.getDatabasePath(prepared.stageName)
            stage.writeText("tampered stage")
            assertThrows(IllegalStateException::class.java) {
                WatchlistRecoveryPromotionCoordinator.promotePreparedRecovery(
                    context, prepared.databaseName, prepared.incidentId,
                    prepared.preview, prepared.confirmedJson
                )
            }
            val status = WatchlistDatabaseCorruptionGuard(context, prepared.databaseName)
                .readIncidentStatus()
            assertEquals("recovery_failed", status?.status)
            assertTrue(official.isFile)
            val afterDigest = official.inputStream().use { input ->
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            assertEquals(originalDigest, afterDigest)
            assertTrue(prepared.rollbackDirectory.isDirectory)
            assertTrue(
                WatchlistRecoveryRollbackStore.loadAndVerifyBound(
                    context, prepared.databaseName
                ).directory.isDirectory
            )
        } finally {
            cleanup(prepared)
        }
    }
}
