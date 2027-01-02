package cn.jiangu.app.data.watchlist

import java.security.MessageDigest

/**
 * A recovery preview bound to the exact UTF-8 backup bytes shown to the user.
 * It deliberately performs no SQLite access and cannot authorize database opening.
 */
internal data class WatchlistRecoveryBackupPreview(
    val createdAt: String,
    val entryCount: Int,
    val contentSha256: String,
    internal val validatedBackup: ValidatedWatchlistBackup
)

internal object WatchlistRecoveryBackupPreviewer {
    fun create(json: String): WatchlistRecoveryBackupPreview {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val validated = WatchlistBackupCodec.parse(json)
        return WatchlistRecoveryBackupPreview(
            createdAt = validated.createdAt.toString(),
            entryCount = validated.entries.size,
            contentSha256 = sha256(bytes),
            validatedBackup = validated.copy(entries = validated.entries.toList())
        )
    }

    /**
     * Re-parses the confirmed bytes and rejects any byte-level change since preview.
     * The returned snapshot is freshly parsed from the confirmed content.
     */
    fun validateUnchanged(
        preview: WatchlistRecoveryBackupPreview,
        confirmedJson: String
    ): ValidatedWatchlistBackup {
        val confirmedBytes = confirmedJson.toByteArray(Charsets.UTF_8)
        val confirmedDigest = sha256(confirmedBytes)
        val expected = preview.contentSha256.toByteArray(Charsets.US_ASCII)
        val actual = confirmedDigest.toByteArray(Charsets.US_ASCII)
        check(MessageDigest.isEqual(expected, actual)) {
            "recovery_backup_changed_after_preview"
        }
        val validated = WatchlistBackupCodec.parse(confirmedJson)
        check(validated.createdAt.toString() == preview.createdAt &&
            validated.entries.size == preview.entryCount
        ) { "recovery_backup_preview_metadata_mismatch" }
        return validated
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
