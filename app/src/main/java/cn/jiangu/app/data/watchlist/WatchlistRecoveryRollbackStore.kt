package cn.jiangu.app.data.watchlist

import android.content.Context
import android.system.Os
import android.system.OsConstants
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/**
 * Creates a separately manifested rollback copy of the current live SQLite files.
 *
 * The caller must close every ordinary database helper before capture. This primitive copies
 * rather than moves/deletes the live files: a failed capture therefore cannot destroy the
 * original database. Promotion is deliberately owned by a later recovery coordinator.
 */
internal object WatchlistRecoveryRollbackStore {
    data class RollbackCopy(
        val incidentId: String,
        val directory: File,
        val fileCount: Int,
        val manifestSha256: String
    )

    private val allowedSuffixes = listOf("", "-wal", "-shm", "-journal")

    fun capture(context: Context, databaseName: String, incidentId: String): RollbackCopy {
        requireDatabaseName(databaseName)
        require(UUID.fromString(incidentId).toString() == incidentId) {
            "rollback_incident_id_invalid"
        }

        val appContext = context.applicationContext
        val incidentStatus = WatchlistDatabaseCorruptionGuard(appContext, databaseName).readIncidentStatus()
        check(incidentStatus != null && incidentStatus.incidentId == incidentId && incidentStatus.status == "recovery_in_progress") {
            "rollback_requires_matching_recovery_in_progress_incident"
        }
        val databaseFile = appContext.getDatabasePath(databaseName).canonicalFile
        val databaseDirectory = databaseFile.parentFile
            ?: error("rollback_database_directory_missing")
        val sourceFiles = allowedSuffixes.map { suffix ->
            File(databaseFile.path + suffix)
        }.filter { it.isFile }
        check(sourceFiles.any { it.canonicalFile == databaseFile }) {
            "rollback_live_database_missing"
        }
        sourceFiles.forEach { source ->
            check(source.canonicalFile.parentFile == databaseDirectory) {
                "rollback_source_outside_database_directory"
            }
        }

        val root = File(appContext.noBackupFilesDir, "database-recovery-rollbacks/$databaseName")
        check(root.isDirectory || root.mkdirs()) { "rollback_root_unavailable" }
        val staging = File(root, ".$incidentId.tmp")
        val finalized = File(root, incidentId)
        check(!staging.exists() && !finalized.exists()) { "rollback_destination_already_exists" }
        check(staging.mkdirs()) { "rollback_staging_directory_unavailable" }

        try {
            val manifestFiles = JSONArray()
            sourceFiles.forEach { source ->
                val sourceDigestBefore = sha256(source)
                val sourceLengthBefore = source.length()
                val sourceModifiedBefore = source.lastModified()
                val destination = File(staging, source.name)
                copyAndSync(source, destination)
                val sourceDigestAfter = sha256(source)
                val destinationDigest = sha256(destination)
                check(
                    sourceLengthBefore == source.length() &&
                        sourceModifiedBefore == source.lastModified() &&
                        sourceDigestBefore == sourceDigestAfter &&
                        sourceDigestBefore == destinationDigest &&
                        sourceLengthBefore == destination.length()
                ) { "rollback_source_changed_or_copy_mismatch:${source.name}" }

                manifestFiles.put(
                    JSONObject()
                        .put("name", source.name)
                        .put("length", destination.length())
                        .put("sha256", destinationDigest)
                )
            }

            val manifest = JSONObject()
                .put("format", "jiangu-database-rollback")
                .put("formatVersion", 1)
                .put("incidentId", incidentId)
                .put("databaseName", databaseName)
                .put("capturedAt", Instant.now().toString())
                .put("files", manifestFiles)
            val manifestFile = File(staging, "manifest.json")
            writeAndSync(manifestFile, manifest.toString().toByteArray(Charsets.UTF_8))
            syncDirectory(staging)

            Files.move(staging.toPath(), finalized.toPath(), StandardCopyOption.ATOMIC_MOVE)
            syncDirectory(root)

            val result = RollbackCopy(
                incidentId = incidentId,
                directory = finalized,
                fileCount = sourceFiles.size,
                manifestSha256 = sha256(File(finalized, "manifest.json"))
            )
            verify(appContext, databaseName, result)
            return result
        } catch (failure: Exception) {
            if (staging.exists()) staging.deleteRecursively()
            throw failure
        }
    }

    /**
     * Adopts a fully published rollback directory left by process death before marker binding.
     *
     * With no marker digest yet, the manifest is not trusted on its own: every listed file must
     * match the still-preserved live database/sidecar set byte-for-byte. The caller must keep all
     * ordinary SQLite helpers closed throughout this comparison and bind the returned digest
     * immediately afterward.
     */
    fun loadAndVerifyUnboundCapture(
        context: Context,
        databaseName: String,
        incidentId: String
    ): RollbackCopy {
        requireDatabaseName(databaseName)
        require(UUID.fromString(incidentId).toString() == incidentId) {
            "rollback_incident_id_invalid"
        }
        val appContext = context.applicationContext
        val guard = WatchlistDatabaseCorruptionGuard(appContext, databaseName)
        val status = guard.readIncidentStatus()
        check(status != null && status.incidentId == incidentId && status.status == "recovery_in_progress") {
            "rollback_requires_matching_recovery_in_progress_incident"
        }
        check(guard.readRollbackBinding() == null) { "rollback_binding_already_exists" }
        val root = File(appContext.noBackupFilesDir, "database-recovery-rollbacks/$databaseName").canonicalFile
        val directory = File(root, incidentId).canonicalFile
        require(directory.parentFile == root && directory.name == incidentId && directory.isDirectory) {
            "rollback_unbound_capture_missing_or_outside_private_root"
        }
        val manifestFile = File(directory, "manifest.json")
        require(manifestFile.canonicalFile.parentFile == directory && manifestFile.isFile) {
            "rollback_manifest_missing"
        }
        val files = JSONObject(manifestFile.readText(Charsets.UTF_8)).getJSONArray("files")
        val rollback = RollbackCopy(incidentId, directory, files.length(), sha256(manifestFile))
        verify(appContext, databaseName, rollback)
        val liveDatabase = appContext.getDatabasePath(databaseName).canonicalFile
        val liveDirectory = liveDatabase.parentFile ?: error("rollback_database_directory_missing")
        val liveFiles = allowedSuffixes.map { suffix -> File(liveDatabase.path + suffix) }.filter { it.isFile }
        val liveNames = liveFiles.map { it.name }.toSet()
        val copiedNames = (0 until files.length()).map { index -> files.getJSONObject(index).getString("name") }.toSet()
        require(liveNames == copiedNames && databaseName in liveNames) { "rollback_unbound_live_file_set_changed" }
        liveFiles.forEach { live ->
            require(live.canonicalFile.parentFile == liveDirectory) { "rollback_source_outside_database_directory" }
            val copied = File(directory, live.name)
            require(live.length() == copied.length() && sha256(live) == sha256(copied)) {
                "rollback_unbound_copy_does_not_match_live_source:" + live.name
            }
        }
        return rollback
    }

    /**
     * Rehydrates the rollback reference from the durable incident marker and verifies it.
     * This is the process-restart path; callers do not supply or trust an in-memory digest.
     */
    fun loadAndVerifyBound(context: Context, databaseName: String): RollbackCopy {
        requireDatabaseName(databaseName)
        val guard = WatchlistDatabaseCorruptionGuard(context.applicationContext, databaseName)
        val binding = guard.readRollbackBinding()
            ?: error("rollback_binding_missing")
        val rollback = RollbackCopy(
            incidentId = binding.incidentId,
            directory = File(binding.directory),
            fileCount = binding.fileCount,
            manifestSha256 = binding.manifestSha256
        )
        verify(context, databaseName, rollback)
        return rollback
    }

    /** Independently verifies the rollback manifest and every copied file without opening SQLite. */
    fun verify(context: Context, databaseName: String, rollback: RollbackCopy): Int {
        require(databaseName.isNotBlank() && databaseName == File(databaseName).name) {
            "rollback_database_name_invalid"
        }
        require(UUID.fromString(rollback.incidentId).toString() == rollback.incidentId) {
            "rollback_incident_id_invalid"
        }
        val root = File(
            context.applicationContext.noBackupFilesDir,
            "database-recovery-rollbacks/$databaseName"
        ).canonicalFile
        val directory = rollback.directory.canonicalFile
        require(directory.parentFile == root && directory.name == rollback.incidentId) {
            "rollback_directory_outside_private_root"
        }
        require(directory.isDirectory) { "rollback_directory_missing" }

        val manifestFile = File(directory, "manifest.json")
        require(manifestFile.canonicalFile.parentFile == directory && manifestFile.isFile) {
            "rollback_manifest_missing"
        }
        check(sha256(manifestFile) == rollback.manifestSha256) {
            "rollback_manifest_digest_mismatch"
        }
        val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
        require(manifest.getString("format") == "jiangu-database-rollback") {
            "rollback_manifest_format_invalid"
        }
        require(manifest.getInt("formatVersion") == 1) { "rollback_manifest_version_unsupported" }
        require(manifest.getString("incidentId") == rollback.incidentId) {
            "rollback_manifest_incident_mismatch"
        }
        require(manifest.getString("databaseName") == databaseName) {
            "rollback_manifest_database_mismatch"
        }
        Instant.parse(manifest.getString("capturedAt"))

        val files = manifest.getJSONArray("files")
        require(files.length() > 0 && files.length() == rollback.fileCount) {
            "rollback_manifest_file_count_mismatch"
        }
        val seen = mutableSetOf<String>()
        var hasMainDatabase = false
        for (index in 0 until files.length()) {
            val item = files.getJSONObject(index)
            val name = item.getString("name")
            require(name in allowedSuffixes.map { databaseName + it }) {
                "rollback_manifest_unexpected_filename"
            }
            require(seen.add(name)) { "rollback_manifest_duplicate_filename" }
            val file = File(directory, name)
            require(file.canonicalFile.parentFile == directory && file.isFile) {
                "rollback_copy_file_missing"
            }
            val expectedLength = item.getLong("length")
            require(expectedLength >= 0L && file.length() == expectedLength) {
                "rollback_copy_length_mismatch"
            }
            val expectedDigest = item.getString("sha256")
            require(expectedDigest.matches(Regex("[0-9a-f]{64}")) && sha256(file) == expectedDigest) {
                "rollback_copy_checksum_mismatch"
            }
            if (name == databaseName) hasMainDatabase = true
        }
        require(hasMainDatabase) { "rollback_main_database_missing" }
        val expectedChildren = seen + "manifest.json"
        require(directory.list()?.toSet() == expectedChildren) {
            "rollback_directory_unexpected_contents"
        }
        return seen.size
    }

    private fun requireDatabaseName(databaseName: String) {
        require(databaseName.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))) {
            "rollback_database_name_invalid"
        }
    }

    private fun copyAndSync(source: File, destination: File) {
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        }
    }

    private fun writeAndSync(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
    }

    private fun syncDirectory(directory: File) {
        val descriptor = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
        try {
            Os.fsync(descriptor)
        } finally {
            Os.close(descriptor)
        }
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
}
