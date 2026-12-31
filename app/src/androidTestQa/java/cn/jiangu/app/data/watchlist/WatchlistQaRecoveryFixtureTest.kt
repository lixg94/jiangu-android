package cn.jiangu.app.data.watchlist

import android.content.Context
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.WatchlistEntry
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/**
 * Explicit instrumentation-only fixture controls for physical QA recovery verification.
 *
 * Invoke one test method at a time with AndroidJUnitRunner -e class. This class is not packaged
 * in the production APK and every mutating operation independently enforces the QA application ID.
 */
@RunWith(AndroidJUnit4::class)
class WatchlistQaRecoveryFixtureTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun createPreservedIncidentFixture() {
        val app = requireQaContext(context)
        val marker = WatchlistDatabaseCorruptionGuard.markerFile(app, WatchlistDatabase.DATABASE_NAME)
        val root = WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(app, WatchlistDatabase.DATABASE_NAME)
        check(!marker.exists()) { "qa_fixture_marker_already_exists_reset_first" }

        // Create a genuine current-schema SQLite database, then close the helper before copying.
        WatchlistDatabase(app).apply {
            writableDatabase
            close()
        }
        val database = app.getDatabasePath(WatchlistDatabase.DATABASE_NAME)
        check(database.isFile && database.length() > 0L) { "qa_fixture_database_missing" }
        check(root.isDirectory || root.mkdirs()) { "qa_fixture_incident_root_unavailable" }

        val incidentId = UUID.randomUUID().toString()
        val createdAt = Instant.now().toString()
        val staging = File(root, ".$incidentId.tmp")
        val destination = File(root, incidentId)
        check(staging.mkdir()) { "qa_fixture_staging_already_exists" }

        try {
            val manifestFiles = JSONArray()
            listOf(
                database,
                File(database.path + "-wal"),
                File(database.path + "-shm"),
                File(database.path + "-journal")
            ).filter { it.isFile }.forEach { source ->
                val target = File(staging, source.name)
                source.copyTo(target, overwrite = false)
                syncFile(target)
                check(source.length() == target.length() && sha256(source) == sha256(target)) {
                    "qa_fixture_copy_verification_failed"
                }
                manifestFiles.put(
                    JSONObject()
                        .put("name", target.name)
                        .put("length", target.length())
                        .put("sha256", sha256(target))
                )
            }
            check((0 until manifestFiles.length()).any {
                manifestFiles.getJSONObject(it).getString("name") == WatchlistDatabase.DATABASE_NAME
            }) { "qa_fixture_main_database_missing" }

            val manifest = JSONObject()
                .put("incidentId", incidentId)
                .put("createdAt", createdAt)
                .put("files", manifestFiles)
            writeAndSync(File(staging, "manifest.json"), manifest.toString().toByteArray(Charsets.UTF_8))
            Files.move(staging.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
            syncDirectory(root)

            val markerJson = JSONObject()
                .put("incidentId", incidentId)
                .put("createdAt", createdAt)
                .put("status", "preserved")
                .put("incidentDirectory", destination.absolutePath)
            writeAtomically(marker, incidentId, markerJson.toString().toByteArray(Charsets.UTF_8))
            val result = WatchlistDatabase.verifyCorruptionIncidentCopy(app)
            assertTrue("Fixture must pass the production incident verifier: ${result.failureReason}", result.verified)
        } catch (failure: Throwable) {
            staging.deleteRecursively()
            destination.deleteRecursively()
            throw failure
        }
    }

    @Test
    fun tamperWithPreservedIncidentFixture() {
        val app = requireQaContext(context)
        val marker = WatchlistDatabaseCorruptionGuard.markerFile(app, WatchlistDatabase.DATABASE_NAME)
        val status = WatchlistDatabase.readCorruptionIncidentStatus(app)
            ?: error("qa_fixture_marker_missing_create_fixture_first")
        check(status.status == "preserved") { "qa_fixture_incident_not_preserved" }
        val directory = File(status.incidentDirectory ?: error("qa_fixture_directory_missing"))
        val manifest = JSONObject(File(directory, "manifest.json").readText(Charsets.UTF_8))
        val files = manifest.getJSONArray("files")
        val mainEntry = (0 until files.length()).map { files.getJSONObject(it) }
            .first { it.getString("name") == WatchlistDatabase.DATABASE_NAME }
        val databaseCopy = File(directory, mainEntry.getString("name"))
        FileOutputStream(databaseCopy, true).use { output ->
            output.write(0x5a)
            output.fd.sync()
        }
        val result = WatchlistDatabase.verifyCorruptionIncidentCopy(app)
        assertFalse("Tampered fixture must fail production verification", result.verified)
    }

    @Test
    fun resetQaFixtureOnly() {
        val app = requireQaContext(context)
        val name = WatchlistDatabase.DATABASE_NAME
        val marker = WatchlistDatabaseCorruptionGuard.markerFile(app, name)
        check(marker.isFile) { "qa_fixture_marker_missing_refusing_cleanup" }
        val status = WatchlistDatabase.readCorruptionIncidentStatus(app)
            ?: error("qa_fixture_marker_unreadable_refusing_cleanup")
        val incidentId = status.incidentId
            ?: error("qa_fixture_incident_id_missing_refusing_cleanup")
        check(UUID.fromString(incidentId).toString() == incidentId) {
            "qa_fixture_incident_id_invalid_refusing_cleanup"
        }
        val root = WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(app, name).canonicalFile
        val boundDirectory = File(
            status.incidentDirectory ?: error("qa_fixture_incident_directory_missing_refusing_cleanup")
        ).canonicalFile
        val expectedDirectory = File(root, incidentId).canonicalFile
        check(boundDirectory == expectedDirectory && boundDirectory.parentFile == root) {
            "qa_fixture_incident_directory_mismatch_refusing_cleanup"
        }
        check(boundDirectory.isDirectory) { "qa_fixture_bound_incident_missing_refusing_cleanup" }
        val manifestFile = File(boundDirectory, "manifest.json")
        check(manifestFile.isFile && manifestFile.canonicalFile.parentFile == boundDirectory) {
            "qa_fixture_manifest_missing_refusing_cleanup"
        }
        val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
        check(manifest.getString("incidentId") == incidentId) {
            "qa_fixture_manifest_identity_mismatch_refusing_cleanup"
        }

        // A sibling incident is a sentinel proving cleanup never recurses over the root.
        val sibling = File(root, UUID.randomUUID().toString())
        check(sibling.mkdirs()) { "qa_fixture_sibling_sentinel_create_failed" }
        val liveDatabase = app.getDatabasePath(name)
        val liveDatabaseDigest = if (liveDatabase.isFile) sha256(liveDatabase) else null
        val sidecars = listOf("-wal", "-shm", "-journal").associateWith { suffix ->
            File(liveDatabase.path + suffix).takeIf { it.isFile }?.let(::sha256)
        }

        check(boundDirectory.deleteRecursively()) { "qa_fixture_bound_incident_delete_failed" }
        check(marker.delete()) { "qa_fixture_marker_delete_failed" }
        assertFalse(marker.exists())
        assertTrue("Unrelated incident directory must survive fixture reset", sibling.isDirectory)
        assertTrue("Live database must remain unchanged",
            if (liveDatabaseDigest == null) !liveDatabase.exists()
            else liveDatabase.isFile && sha256(liveDatabase) == liveDatabaseDigest)
        sidecars.forEach { (suffix, digest) ->
            val file = File(liveDatabase.path + suffix)
            assertTrue("Live SQLite sidecar changed: $suffix",
                if (digest == null) !file.exists() else file.isFile && sha256(file) == digest)
        }
        check(sibling.delete()) { "qa_fixture_sibling_sentinel_cleanup_failed" }
    }

    @Test
    fun createNonEmptyWatchlistFixture() {
        val app = requireQaContext(context)
        val database = WatchlistDatabase(app)
        try {
            check(database.getActiveEntries().isEmpty()) {
                "qa_non_empty_fixture_requires_empty_watchlist"
            }
            val createdAt = Instant.parse("2027-01-01T00:00:00Z")
            val fixtures = listOf(
                WatchlistEntry(
                    id = UUID.fromString("10000000-0000-4000-8000-000000000001"),
                    security = Security(
                        id = SecurityId("SSE:600000"),
                        symbol = "600000",
                        name = "浦发银行",
                        exchange = Exchange.SSE,
                        board = "主板"
                    ),
                    note = "QA恢复校验-银行样例A",
                    sortOrder = 10L,
                    createdAt = createdAt,
                    updatedAt = createdAt
                ),
                WatchlistEntry(
                    id = UUID.fromString("10000000-0000-4000-8000-000000000002"),
                    security = Security(
                        id = SecurityId("SZSE:000001"),
                        symbol = "000001",
                        name = "平安银行",
                        exchange = Exchange.SZSE,
                        board = "主板"
                    ),
                    note = "QA恢复校验-银行样例B",
                    sortOrder = 20L,
                    createdAt = createdAt,
                    updatedAt = createdAt
                )
            )
            fixtures.forEach(database::insertEntryAndOutbox)
            val active = database.getActiveEntries()
            check(active == fixtures) { "qa_non_empty_fixture_database_verification_failed" }
            val exported = JSONObject(database.exportBackupJson())
            val entries = exported.getJSONArray("entries")
            check(entries.length() == 2) { "qa_non_empty_fixture_export_count_mismatch" }
            check(entries.getJSONObject(0).getString("symbol") == "600000")
            check(entries.getJSONObject(1).getString("symbol") == "000001")
            check(entries.getJSONObject(0).getString("note") == "QA恢复校验-银行样例A")
            check(entries.getJSONObject(1).getString("note") == "QA恢复校验-银行样例B")
        } finally {
            database.close()
        }
    }

    @Test
    fun productionApplicationIdIsRejectedBeforeMutation() {
        val failure = runCatching { requireQaPackageName("cn.jiangu.app") }.exceptionOrNull()
        assertTrue("Production application ID must be rejected", failure is IllegalStateException)
    }

    private fun requireQaContext(candidate: Context): Context {
        requireQaPackageName(candidate.packageName)
        return candidate.applicationContext
    }

    private fun requireQaPackageName(packageName: String) {
        check(packageName == QA_APPLICATION_ID) { "qa_fixture_forbidden_application_id:$packageName" }
    }

    private fun writeAtomically(target: File, identity: String, bytes: ByteArray) {
        val temporary = File(target.parentFile, "${target.name}.$identity.tmp")
        writeAndSync(temporary, bytes)
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
        syncDirectory(target.parentFile!!)
    }

    private fun writeAndSync(file: File, bytes: ByteArray) {
        check(file.parentFile?.isDirectory == true || file.parentFile?.mkdirs() == true)
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
    }

    private fun syncFile(file: File) {
        FileOutputStream(file, true).use { it.fd.sync() }
    }

    private fun syncDirectory(directory: File) {
        // Directory fsync is best-effort on Android filesystems; file contents and atomic rename
        // remain mandatory. The production guard performs its own strict directory fsync.
        runCatching {
            val descriptor = android.system.Os.open(
                directory.absolutePath,
                android.system.OsConstants.O_RDONLY,
                0
            )
            try { android.system.Os.fsync(descriptor) } finally { android.system.Os.close(descriptor) }
        }.getOrThrow()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val QA_APPLICATION_ID = "cn.jiangu.app.qa"
    }
}
