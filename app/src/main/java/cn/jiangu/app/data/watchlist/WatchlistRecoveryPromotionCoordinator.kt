package cn.jiangu.app.data.watchlist

import android.content.Context
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant

/**
 * Promotes an already prepared, durably bound recovery stage to the official SQLite path.
 *
 * Preparation (user confirmation, rollback capture/binding, and stage creation/binding) is
 * deliberately a separate gate. This coordinator never opens the ordinary helper while the
 * incident marker exists. Its caller must supply the exact backup bytes confirmed by the user.
 */
internal object WatchlistRecoveryPromotionCoordinator {

    fun promotePreparedRecovery(
        context: Context,
        databaseName: String,
        incidentId: String,
        preview: WatchlistRecoveryBackupPreview,
        confirmedJson: String
    ): WatchlistRecoveryCompletion = WatchlistDatabase.withExclusiveOperation {
        val appContext = context.applicationContext
        val backup = WatchlistRecoveryBackupPreviewer.validateUnchanged(preview, confirmedJson)
        val backupSha256 = preview.contentSha256
        val guard = WatchlistDatabaseCorruptionGuard(appContext, databaseName)

        val initialStatus = guard.readIncidentStatus()
        if (initialStatus == null) {
            val completed = guard.readRecoveryCompletion(incidentId)
                ?: error("recovery_incident_marker_and_completion_missing")
            check(completed.databaseName == databaseName &&
                completed.backupSha256 == backupSha256 &&
                completed.entryCount == preview.entryCount &&
                completed.schemaVersion == WatchlistDatabase.DATABASE_VERSION) {
                "recovery_completion_record_does_not_match_confirmed_backup"
            }
            WatchlistRecoveryDatabase.verifyPromotedDatabase(
                appContext, databaseName, completed.databaseSha256, backup
            )
            return@withExclusiveOperation completed
        }
        check(initialStatus.incidentId == incidentId) { "recovery_incident_id_mismatch" }
        check(initialStatus.status in setOf("recovery_in_progress", "recovery_failed", "recovered")) {
            "recovery_promotion_requires_active_incident"
        }
        if (initialStatus.status == "recovery_failed") {
            guard.transitionRecoveryStatus(
                incidentId, "recovery_failed", "recovery_in_progress"
            )
        }

        try {
            val currentStatus = guard.readIncidentStatus()
                ?: error("recovery_incident_marker_missing")
            if (currentStatus.status == "recovery_in_progress") {
                val rollback = WatchlistRecoveryRollbackStore.loadAndVerifyBound(appContext, databaseName)
                check(rollback.incidentId == incidentId) { "recovery_rollback_incident_mismatch" }
            }
            val staged = WatchlistRecoveryDatabase.loadAndVerifyBound(
                appContext, guard, backup, backupSha256
            )
            val stagingBinding = guard.readStagingBinding()
                ?: error("recovery_staging_binding_missing")
            check(stagingBinding.incidentId == incidentId) { "recovery_staging_incident_mismatch" }
            check(staged.sha256 == stagingBinding.databaseSha256) {
                "recovery_staging_digest_changed"
            }

            val officialFile = appContext.getDatabasePath(databaseName).canonicalFile
            val databaseDirectory = officialFile.parentFile
                ?: error("recovery_database_directory_missing")
            check(officialFile.parentFile == databaseDirectory.canonicalFile) {
                "recovery_official_database_path_invalid"
            }
            check(databaseDirectory.isDirectory || databaseDirectory.mkdirs()) {
                "recovery_database_directory_unavailable"
            }

            val temporary = File(databaseDirectory, ".$databaseName.$incidentId.promotion.tmp")
            val sidecars = listOf("-wal", "-shm", "-journal").map { File(officialFile.path + it) }

            // Content-based idempotency: a prior process may have completed the atomic move.
            val alreadyPromoted = officialFile.isFile &&
                sidecars.none { it.exists() } &&
                sha256(officialFile) == staged.sha256

            if (!alreadyPromoted) {
                // The rollback copy and immutable stage are both verified before touching live files.
                if (temporary.exists()) {
                    check(temporary.isFile && temporary.canonicalFile.parentFile == databaseDirectory.canonicalFile) {
                        "recovery_promotion_temp_path_invalid"
                    }
                    check(temporary.delete()) { "recovery_promotion_temp_cleanup_failed" }
                    syncDirectory(databaseDirectory)
                }
                copyAndSync(staged.file, temporary)
                check(sha256(temporary) == staged.sha256) {
                    "recovery_promotion_temp_digest_mismatch"
                }

                sidecars.forEach { sidecar ->
                    if (sidecar.exists()) {
                        check(sidecar.isFile && sidecar.canonicalFile.parentFile == databaseDirectory.canonicalFile) {
                            "recovery_live_sidecar_path_invalid"
                        }
                        check(sidecar.delete()) { "recovery_live_sidecar_delete_failed:${sidecar.name}" }
                    }
                }
                syncDirectory(databaseDirectory)

                // No non-atomic fallback: a failed atomic replace leaves quarantine in place.
                Files.move(
                    temporary.toPath(),
                    officialFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
                syncDirectory(databaseDirectory)
            }

            val verified = WatchlistRecoveryDatabase.verifyPromotedDatabase(
                appContext, databaseName, staged.sha256, backup
            )
            check(verified.entryCount == preview.entryCount) {
                "recovery_promoted_entry_count_mismatch"
            }

            val status = guard.readIncidentStatus()
                ?: error("recovery_incident_marker_missing_after_promotion")
            if (status.status == "recovery_in_progress") {
                guard.transitionRecoveryStatus(
                    incidentId, "recovery_in_progress", "recovered"
                )
            } else {
                check(status.status == "recovered") { "recovery_incident_status_changed" }
            }

            val existingCompletion = guard.readRecoveryCompletion(incidentId)
            val completion = existingCompletion ?: WatchlistRecoveryCompletion(
                incidentId = incidentId,
                completedAt = Instant.now().toString(),
                databaseName = databaseName,
                databaseSha256 = verified.sha256,
                backupSha256 = backupSha256,
                entryCount = verified.entryCount,
                schemaVersion = WatchlistDatabase.DATABASE_VERSION
            )
            check(completion.databaseName == databaseName &&
                completion.databaseSha256 == verified.sha256 &&
                completion.backupSha256 == backupSha256 &&
                completion.entryCount == verified.entryCount &&
                completion.schemaVersion == WatchlistDatabase.DATABASE_VERSION) {
                "recovery_completion_record_does_not_match_verified_database"
            }
            guard.finalizeRecoveredIncident(completion)
        } catch (failure: Exception) {
            val status = guard.readIncidentStatus()
            if (status?.incidentId == incidentId && status.status == "recovery_in_progress") {
                runCatching {
                    guard.transitionRecoveryStatus(
                        incidentId,
                        "recovery_in_progress",
                        "recovery_failed",
                        failure.javaClass.simpleName
                    )
                }
            }
            throw failure
        }
    }

    private fun copyAndSync(source: File, destination: File) {
        check(!destination.exists()) { "recovery_promotion_temp_already_exists" }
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
