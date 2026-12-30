package cn.jiangu.app.data.watchlist

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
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
internal data class WatchlistCorruptionIncidentStatus(
    val incidentId: String?,
    val createdAt: String?,
    val status: String,
    val incidentDirectory: String?,
    val failureType: String?
)

internal class WatchlistDatabaseCorruptionGuard(
    context: Context,
    private val databaseName: String,
    private val incidentRoot: File = defaultIncidentRoot(context, databaseName)
) : DatabaseErrorHandler {
    private val marker = markerFile(context, databaseName)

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

        val temporary = File(marker.parentFile, "${marker.name}.$incidentId.tmp")
        writeAndSync(temporary, json.toString().toByteArray(Charsets.UTF_8))
        Files.move(
            temporary.toPath(),
            marker.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING
        )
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
