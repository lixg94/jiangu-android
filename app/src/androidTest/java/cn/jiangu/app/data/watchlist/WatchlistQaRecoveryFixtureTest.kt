package cn.jiangu.app.data.watchlist

import android.content.Context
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
        WatchlistDatabaseCorruptionGuard.markerFile(app, name).delete()
        WatchlistDatabaseCorruptionGuard.defaultIncidentRoot(app, name).deleteRecursively()
        val database = app.getDatabasePath(name)
        listOf(database, File(database.path + "-wal"), File(database.path + "-shm"), File(database.path + "-journal"))
            .forEach { file -> check(!file.exists() || file.delete()) { "qa_fixture_database_reset_failed" } }
        assertFalse(WatchlistDatabaseCorruptionGuard.markerFile(app, name).exists())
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
