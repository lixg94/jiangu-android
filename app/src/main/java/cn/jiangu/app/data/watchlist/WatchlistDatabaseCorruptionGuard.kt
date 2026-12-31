package cn.jiangu.app.data.watchlist

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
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
 * Preserves SQLite files before quarantining a database after SQLite reports corruption.
 *
 * The incident marker is written before file copying. If preservation fails, the marker still
 * blocks future helper opens; the original database is never deleted or recreated here.
 */
data class WatchlistIncidentVerificationResult(
    val verified: Boolean,
    val failureReason: String?,
    val verifiedFiles: Int
)

data class WatchlistCorruptionIncidentStatus(
    val incidentId: String?,
    val createdAt: String?,
    val status: String,
    val incidentDirectory: String?,
    val failureType: String?
)

internal data class WatchlistRollbackBinding(
    val incidentId: String,
    val databaseName: String,
    val directory: String,
    val fileCount: Int,
    val manifestSha256: String
)

internal data class WatchlistStagingBinding(
    val incidentId: String,
    val databaseName: String,
    val stagingFileName: String,
    val entryCount: Int,
    val databaseSha256: String,
    val backupSha256: String
)

internal data class WatchlistRecoveryCompletion(
    val incidentId: String,
    val completedAt: String,
    val databaseName: String,
    val databaseSha256: String,
    val backupSha256: String,
    val entryCount: Int,
    val schemaVersion: Int
)

internal class WatchlistDatabaseCorruptionGuard(
    context: Context,
    private val databaseName: String,
    private val incidentRoot: File = defaultIncidentRoot(context, databaseName)
) : DatabaseErrorHandler {
    private val appContext = context.applicationContext
    private val marker = markerFile(appContext, databaseName)

    @Volatile
    private var corruptionObserved = marker.exists()

    @Volatile
    var lastIncidentDirectory: File? = null
        private set

    fun isQuarantined(): Boolean = corruptionObserved || marker.exists()

    /** Reads only the private marker; deliberately does not open SQLite. */
    fun readIncidentStatus(): WatchlistCorruptionIncidentStatus? {
        if (!marker.exists()) return null
        return runCatching {
            val json = JSONObject(marker.readText(Charsets.UTF_8))
            WatchlistCorruptionIncidentStatus(
                incidentId = json.optString("incidentId").takeIf { it.isNotBlank() },
                createdAt = json.optString("createdAt").takeIf { it.isNotBlank() },
                status = json.optString("status").takeIf { it.isNotBlank() } ?: "unknown",
                incidentDirectory = json.optString("incidentDirectory").takeIf { it.isNotBlank() },
                failureType = json.optString("failureType").takeIf { it.isNotBlank() }
            )
        }.getOrElse {
            WatchlistCorruptionIncidentStatus(
                incidentId = null,
                createdAt = null,
                status = "marker_unreadable",
                incidentDirectory = null,
                failureType = it.javaClass.simpleName
            )
        }
    }

    /** Verifies the preserved incident copy without opening or mutating SQLite. */
    fun verifyIncidentCopy(): WatchlistIncidentVerificationResult {
        val status = readIncidentStatus()
            ?: return WatchlistIncidentVerificationResult(false, "incident_marker_missing", 0)
        if (status.status != "preserved") {
            return WatchlistIncidentVerificationResult(false, "incident_not_preserved", 0)
        }
        val incidentId = status.incidentId
            ?: return WatchlistIncidentVerificationResult(false, "incident_id_missing", 0)
        val directoryPath = status.incidentDirectory
            ?: return WatchlistIncidentVerificationResult(false, "incident_directory_missing", 0)

        return runCatching {
            val root = incidentRoot.canonicalFile
            val directory = File(directoryPath).canonicalFile
            require(directory.parentFile == root && directory.name == incidentId) {
                "incident_directory_outside_private_root"
            }
            require(directory.isDirectory) { "incident_directory_missing" }

            val manifestFile = File(directory, "manifest.json")
            require(manifestFile.canonicalFile.parentFile == directory && manifestFile.isFile) {
                "incident_manifest_missing"
            }
            val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
            require(manifest.getString("incidentId") == incidentId) {
                "incident_manifest_id_mismatch"
            }
            require(manifest.getString("createdAt") == status.createdAt) {
                "incident_manifest_timestamp_mismatch"
            }

            val files = manifest.getJSONArray("files")
            require(files.length() > 0) { "incident_manifest_files_empty" }
            val seen = mutableSetOf<String>()
            var verified = 0
            var hasMainDatabase = false
            for (index in 0 until files.length()) {
                val item = files.getJSONObject(index)
                val name = item.getString("name")
                require(name.isNotBlank() && name == File(name).name && name != "." && name != "..") {
                    "incident_manifest_unsafe_filename"
                }
                require(name in setOf(databaseName, "$databaseName-wal", "$databaseName-shm", "$databaseName-journal")) {
                    "incident_manifest_unexpected_filename"
                }
                require(seen.add(name)) { "incident_manifest_duplicate_filename" }

                val file = File(directory, name)
                require(file.canonicalFile.parentFile == directory && file.isFile) {
                    "incident_copy_file_missing"
                }
                val expectedLength = item.getLong("length")
                require(expectedLength >= 0L && file.length() == expectedLength) {
                    "incident_copy_length_mismatch"
                }
                val expectedDigest = item.getString("sha256")
                require(expectedDigest.matches(Regex("[0-9a-f]{64}")) && sha256(file) == expectedDigest) {
                    "incident_copy_checksum_mismatch"
                }
                if (name == databaseName) hasMainDatabase = true
                verified++
            }
            require(hasMainDatabase) { "incident_main_database_missing" }
            WatchlistIncidentVerificationResult(true, null, verified)
        }.getOrElse { failure ->
            WatchlistIncidentVerificationResult(
                false,
                failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName,
                0
            )
        }
    }

    /**
     * Durably binds a closed, independently verified staging database to the active incident.
     * The backup digest binds the stage to the exact bytes selected during preview/confirmation.
     */
    internal fun bindStagingDatabase(
        incidentId: String,
        stagingFileName: String,
        entryCount: Int,
        databaseSha256: String,
        backupSha256: String
    ): WatchlistStagingBinding {
        require(stagingFileName.endsWith(".recovery-staging.db") &&
            stagingFileName == File(stagingFileName).name) { "recovery_staging_filename_invalid" }
        require(entryCount >= 0) { "recovery_staging_entry_count_invalid" }
        require(databaseSha256.matches(Regex("[0-9a-f]{64}"))) { "recovery_staging_database_digest_invalid" }
        require(backupSha256.matches(Regex("[0-9a-f]{64}"))) { "recovery_staging_backup_digest_invalid" }
        check(marker.isFile) { "incident_marker_missing" }
        val current = JSONObject(marker.readText(Charsets.UTF_8))
        check(current.optString("incidentId") == incidentId) { "incident_id_mismatch" }
        check(current.optString("status") in setOf("recovery_in_progress", "recovered")) {
            "recovery_staging_binding_requires_active_recovery"
        }
        require(UUID.fromString(incidentId).toString() == incidentId) {
            "recovery_staging_incident_id_invalid"
        }
        check(!current.has("stagingFileName") && !current.has("stagingEntryCount") &&
            !current.has("stagingDatabaseSha256") && !current.has("stagingBackupSha256")) {
            "recovery_staging_binding_already_exists"
        }
        val stagingFile = appContext.getDatabasePath(stagingFileName).canonicalFile
        val databaseDirectory = appContext.getDatabasePath(databaseName).parentFile?.canonicalFile
            ?: error("recovery_staging_database_directory_missing")
        require(stagingFile.parentFile == databaseDirectory && stagingFile.isFile && stagingFile.length() > 0L) {
            "recovery_staging_file_missing_or_outside_database_directory"
        }
        require(listOf("-wal", "-shm", "-journal").none { File(stagingFile.path + it).exists() }) {
            "recovery_staging_sidecar_present"
        }
        check(sha256(stagingFile) == databaseSha256) { "recovery_staging_database_digest_mismatch" }
        current.put("stagingFileName", stagingFileName)
        current.put("stagingEntryCount", entryCount)
        current.put("stagingDatabaseSha256", databaseSha256)
        current.put("stagingBackupSha256", backupSha256)
        current.put("updatedAt", Instant.now().toString())
        persistMarker(current, incidentId)
        return readStagingBinding() ?: error("recovery_staging_binding_missing_after_persist")
    }

    /** Reads the durable staging identity; partial or unsafe marker fields fail closed. */
    internal fun readStagingBinding(): WatchlistStagingBinding? {
        check(marker.isFile) { "incident_marker_missing" }
        val current = JSONObject(marker.readText(Charsets.UTF_8))
        check(current.optString("status") in setOf("recovery_in_progress", "recovered")) {
            "recovery_staging_binding_requires_active_recovery"
        }
        val keys = listOf("stagingFileName", "stagingEntryCount", "stagingDatabaseSha256", "stagingBackupSha256")
        val present = keys.count { current.has(it) }
        if (present == 0) return null
        check(present == keys.size) { "recovery_staging_binding_incomplete" }
        val incidentId = current.getString("incidentId")
        check(UUID.fromString(incidentId).toString() == incidentId) { "recovery_staging_incident_id_invalid" }
        val fileName = current.getString("stagingFileName")
        check(fileName.endsWith(".recovery-staging.db") && fileName == File(fileName).name) {
            "recovery_staging_filename_invalid"
        }
        val count = current.getInt("stagingEntryCount")
        check(count >= 0) { "recovery_staging_entry_count_invalid" }
        val databaseDigest = current.getString("stagingDatabaseSha256")
        val backupDigest = current.getString("stagingBackupSha256")
        check(databaseDigest.matches(Regex("[0-9a-f]{64}"))) { "recovery_staging_database_digest_invalid" }
        check(backupDigest.matches(Regex("[0-9a-f]{64}"))) { "recovery_staging_backup_digest_invalid" }
        return WatchlistStagingBinding(
            incidentId, databaseName, fileName, count, databaseDigest, backupDigest
        )
    }

    /**
     * Durably binds one verified rollback copy to the active incident marker.
     * The marker digest is the trust anchor used after process recreation.
     */
    internal fun bindRollbackCopy(
        incidentId: String,
        directory: File,
        fileCount: Int,
        manifestSha256: String
    ): WatchlistRollbackBinding {
        require(fileCount > 0) { "rollback_binding_file_count_invalid" }
        require(manifestSha256.matches(Regex("[0-9a-f]{64}"))) {
            "rollback_binding_manifest_digest_invalid"
        }
        check(marker.isFile) { "incident_marker_missing" }
        val current = JSONObject(marker.readText(Charsets.UTF_8))
        check(current.optString("incidentId") == incidentId) { "incident_id_mismatch" }
        check(current.optString("status") == "recovery_in_progress") {
            "rollback_binding_requires_recovery_in_progress"
        }
        require(UUID.fromString(incidentId).toString() == incidentId) {
            "rollback_binding_incident_id_invalid"
        }
        val expectedDirectory = File(
            appContext.noBackupFilesDir,
            "database-recovery-rollbacks/$databaseName/$incidentId"
        ).canonicalFile
        val actualDirectory = directory.canonicalFile
        require(actualDirectory == expectedDirectory) { "rollback_binding_directory_invalid" }
        val verifiedFiles = WatchlistRecoveryRollbackStore.verify(
            appContext,
            databaseName,
            WatchlistRecoveryRollbackStore.RollbackCopy(
                incidentId = incidentId,
                directory = actualDirectory,
                fileCount = fileCount,
                manifestSha256 = manifestSha256
            )
        )
        check(verifiedFiles == fileCount) { "rollback_binding_file_count_mismatch" }
        check(
            !current.has("rollbackDirectory") &&
                !current.has("rollbackFileCount") &&
                !current.has("rollbackManifestSha256") &&
                !current.has("rollbackDatabaseName")
        ) { "rollback_binding_already_exists" }

        current.put("rollbackDirectory", actualDirectory.absolutePath)
        current.put("rollbackFileCount", fileCount)
        current.put("rollbackManifestSha256", manifestSha256)
        current.put("rollbackDatabaseName", databaseName)
        current.put("updatedAt", Instant.now().toString())
        persistMarker(current, incidentId)
        return readRollbackBinding()
            ?: error("rollback_binding_missing_after_persist")
    }

    /** Reads and validates the marker's durable rollback identity without opening SQLite. */
    internal fun readRollbackBinding(): WatchlistRollbackBinding? {
        check(marker.isFile) { "incident_marker_missing" }
        val current = JSONObject(marker.readText(Charsets.UTF_8))
        check(current.optString("status") == "recovery_in_progress") {
            "rollback_binding_requires_recovery_in_progress"
        }
        val keys = listOf(
            "rollbackDirectory", "rollbackFileCount",
            "rollbackManifestSha256", "rollbackDatabaseName"
        )
        val present = keys.count { current.has(it) }
        if (present == 0) return null
        check(present == keys.size) { "rollback_binding_incomplete" }
        val incidentId = current.getString("incidentId")
        check(UUID.fromString(incidentId).toString() == incidentId) {
            "rollback_binding_incident_id_invalid"
        }
        val boundDatabaseName = current.getString("rollbackDatabaseName")
        check(boundDatabaseName == databaseName) { "rollback_binding_database_mismatch" }
        val count = current.getInt("rollbackFileCount")
        check(count > 0) { "rollback_binding_file_count_invalid" }
        val digest = current.getString("rollbackManifestSha256")
        check(digest.matches(Regex("[0-9a-f]{64}"))) { "rollback_binding_manifest_digest_invalid" }
        val directory = File(current.getString("rollbackDirectory")).canonicalFile
        val expectedDirectory = File(
            appContext.noBackupFilesDir,
            "database-recovery-rollbacks/$databaseName/$incidentId"
        ).canonicalFile
        check(directory == expectedDirectory) { "rollback_binding_directory_invalid" }
        return WatchlistRollbackBinding(
            incidentId = incidentId,
            databaseName = boundDatabaseName,
            directory = directory.absolutePath,
            fileCount = count,
            manifestSha256 = digest
        )
    }

    /**
     * Performs one compare-and-set transition on the durable incident marker.
     * This is intentionally not a general quarantine bypass: every transition keeps the
     * marker in place, and normal database access remains blocked throughout recovery.
     */
    internal fun transitionRecoveryStatus(
        incidentId: String,
        expectedStatus: String,
        newStatus: String,
        failureType: String? = null
    ): WatchlistCorruptionIncidentStatus {
        require(incidentId.isNotBlank()) { "incident_id_missing" }
        require(
            (expectedStatus == "preserved" && newStatus == "recovery_in_progress") ||
                (expectedStatus == "recovery_failed" && newStatus == "recovery_in_progress") ||
                (expectedStatus == "recovery_in_progress" && newStatus in setOf("recovery_failed", "recovered"))
        ) { "recovery_status_transition_not_allowed" }

        check(marker.isFile) { "incident_marker_missing" }
        val current = JSONObject(marker.readText(Charsets.UTF_8))
        check(current.optString("incidentId") == incidentId) { "incident_id_mismatch" }
        check(current.optString("status") == expectedStatus) { "incident_status_changed" }

        current.put("status", newStatus)
        current.put("updatedAt", Instant.now().toString())
        if (failureType == null) current.remove("failureType") else current.put("failureType", failureType)
        persistMarker(current, incidentId)

        return readIncidentStatus()
            ?: error("incident_marker_missing_after_transition")
    }

    /**
     * Retires quarantine only after the coordinator has independently verified the promoted
     * database and moved the incident marker to "recovered". A durable completion record is
     * committed before marker deletion. If deletion or directory sync fails, quarantine remains.
     *
     * The operation is idempotent after a process death between marker deletion and caller
     * acknowledgement: an absent marker is accepted only when the exact completion record exists.
     */
    internal fun finalizeRecoveredIncident(
        completion: WatchlistRecoveryCompletion
    ): WatchlistRecoveryCompletion {
        require(completion.incidentId.isNotBlank()) { "incident_id_missing" }
        require(completion.databaseName == databaseName) { "recovery_database_name_mismatch" }
        require(completion.databaseSha256.matches(Regex("[0-9a-f]{64}"))) {
            "recovery_database_digest_invalid"
        }
        require(completion.backupSha256.matches(Regex("[0-9a-f]{64}"))) {
            "recovery_backup_digest_invalid"
        }
        require(completion.entryCount >= 0 && completion.schemaVersion > 0) {
            "recovery_completion_metadata_invalid"
        }
        Instant.parse(completion.completedAt)

        val recordFile = completionRecordFile(completion.incidentId)
        if (!marker.exists()) {
            val existing = readCompletion(recordFile)
            check(existing == completion) { "recovery_completion_record_missing_or_mismatched" }
            corruptionObserved = false
            return existing
        }

        val current = JSONObject(marker.readText(Charsets.UTF_8))
        check(current.optString("incidentId") == completion.incidentId) {
            "incident_id_mismatch"
        }
        check(current.optString("status") == "recovered") {
            "incident_not_recovered"
        }

        val existing = if (recordFile.isFile) readCompletion(recordFile) else null
        if (existing != null) {
            check(existing == completion) { "recovery_completion_record_mismatch" }
        } else {
            val json = completion.toJson()
            val temporary = File(recordFile.parentFile, "${recordFile.name}.tmp")
            writeAndSync(temporary, json.toString().toByteArray(Charsets.UTF_8))
            Files.move(
                temporary.toPath(),
                recordFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE
            )
            syncDirectory(recordFile.parentFile!!)
        }

        check(marker.delete()) { "incident_marker_retirement_failed" }
        syncDirectory(marker.parentFile!!)
        corruptionObserved = false
        return completion
    }

    /** Returns the durable completion record so a process restart can resume retirement exactly. */
    internal fun readRecoveryCompletion(incidentId: String): WatchlistRecoveryCompletion? {
        require(incidentId.isNotBlank()) { "incident_id_missing" }
        val file = completionRecordFile(incidentId)
        return if (file.isFile) readCompletion(file) else null
    }

    private fun readCompletion(file: File): WatchlistRecoveryCompletion {
        check(file.isFile) { "recovery_completion_record_missing" }
        val json = JSONObject(file.readText(Charsets.UTF_8))
        return WatchlistRecoveryCompletion(
            incidentId = json.getString("incidentId"),
            completedAt = json.getString("completedAt"),
            databaseName = json.getString("databaseName"),
            databaseSha256 = json.getString("databaseSha256"),
            backupSha256 = json.getString("backupSha256"),
            entryCount = json.getInt("entryCount"),
            schemaVersion = json.getInt("schemaVersion")
        )
    }

    private fun WatchlistRecoveryCompletion.toJson(): JSONObject = JSONObject()
        .put("incidentId", incidentId)
        .put("completedAt", completedAt)
        .put("databaseName", databaseName)
        .put("databaseSha256", databaseSha256)
        .put("backupSha256", backupSha256)
        .put("entryCount", entryCount)
        .put("schemaVersion", schemaVersion)

    private fun completionRecordFile(incidentId: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(incidentId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(marker.parentFile, "$databaseName.recovery-completion-$digest.json")
    }

    private fun syncDirectory(directory: File) {
        val descriptor = Os.open(
            directory.absolutePath,
            OsConstants.O_RDONLY,
            0
        )
        try {
            Os.fsync(descriptor)
        } finally {
            Os.close(descriptor)
        }
    }

    fun assertAvailable() {
        check(!isQuarantined()) {
            "The local watchlist database is quarantined after a corruption event. " +
                "Restore from a verified backup or explicitly reset it; automatic recreation is blocked."
        }
    }

    override fun onCorruption(dbObj: SQLiteDatabase) {
        corruptionObserved = true
        val incidentId = UUID.randomUUID().toString()
        val createdAt = Instant.now().toString()
        var markerPersisted = false
        try {
            writeMarker(incidentId, createdAt, "preserving", null, null)
            markerPersisted = true

            val preserved = preserveFiles(dbObj.path, incidentId, createdAt)
            lastIncidentDirectory = preserved
            writeMarker(incidentId, createdAt, "preserved", preserved.absolutePath, null)
        } catch (failure: Exception) {
            if (!markerPersisted) {
                throw IllegalStateException(
                    "Unable to persist the database corruption marker; database access must stop.",
                    failure
                )
            }
            // The initial durable marker remains if this status update also fails.
            runCatching {
                writeMarker(
                    incidentId,
                    createdAt,
                    "preservation_failed",
                    null,
                    failure.javaClass.simpleName
                )
            }
        } finally {
            // Match the platform handler's close behavior, but never delete the original files.
            runCatching { dbObj.close() }
        }
    }

    private fun preserveFiles(databasePath: String, incidentId: String, createdAt: String): File {
        val mainFile = File(databasePath)
        check(mainFile.isFile) { "The original database file is unavailable" }

        check(incidentRoot.isDirectory || incidentRoot.mkdirs()) {
            "Unable to create the private database incident directory"
        }
        val staging = File(incidentRoot, ".$incidentId.tmp")
        check(staging.mkdirs()) { "Unable to create the incident staging directory" }
        val finalized = File(incidentRoot, incidentId)

        val sourceFiles = listOf(
            mainFile,
            File("$databasePath-wal"),
            File("$databasePath-shm"),
            File("$databasePath-journal")
        ).filter { it.isFile }

        val manifestFiles = JSONArray()
        sourceFiles.forEach { source ->
            val destination = File(staging, source.name)
            val originalLength = source.length()
            copyAndSync(source, destination)
            val sourceDigest = sha256(source)
            val preservedDigest = sha256(destination)
            check(originalLength == destination.length() && sourceDigest == preservedDigest) {
                "Preserved file verification failed for ${source.name}"
            }
            manifestFiles.put(
                JSONObject()
                    .put("name", source.name)
                    .put("length", destination.length())
                    .put("sha256", preservedDigest)
            )
        }

        val manifest = JSONObject()
            .put("incidentId", incidentId)
            .put("createdAt", createdAt)
            .put("files", manifestFiles)
        writeAndSync(File(staging, "manifest.json"), manifest.toString().toByteArray(Charsets.UTF_8))

        // Staging and final directories share a parent, so this is a same-filesystem rename.
        Files.move(staging.toPath(), finalized.toPath(), StandardCopyOption.ATOMIC_MOVE)
        return finalized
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

    private fun writeMarker(
        incidentId: String,
        createdAt: String,
        status: String,
        incidentDirectory: String?,
        failureType: String?
    ) {
        val json = JSONObject()
            .put("incidentId", incidentId)
            .put("createdAt", createdAt)
            .put("status", status)
        if (incidentDirectory != null) json.put("incidentDirectory", incidentDirectory)
        if (failureType != null) json.put("failureType", failureType)

        persistMarker(json, incidentId)
    }

    private fun persistMarker(json: JSONObject, incidentId: String) {
        val temporary = File(marker.parentFile, "${marker.name}.$incidentId.tmp")
        writeAndSync(temporary, json.toString().toByteArray(Charsets.UTF_8))
        Files.move(
            temporary.toPath(),
            marker.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
        syncDirectory(marker.parentFile!!)
    }

    private fun writeAndSync(file: File, bytes: ByteArray) {
        val parent = file.parentFile
        check(parent != null && (parent.isDirectory || parent.mkdirs())) {
            "Unable to create private incident storage"
        }
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.fd.sync()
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
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    companion object {
        fun markerFile(context: Context, databaseName: String): File =
            File(context.noBackupFilesDir, "$databaseName.corruption-incident.json")

        fun defaultIncidentRoot(context: Context, databaseName: String): File =
            File(context.noBackupFilesDir, "database-incidents/$databaseName")
    }
}
