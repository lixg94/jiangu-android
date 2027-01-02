package cn.jiangu.app.data.supabase

import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.RemoteWatchlistChange
import cn.jiangu.app.domain.model.SyncMutation
import cn.jiangu.app.domain.model.SyncOperationType
import cn.jiangu.app.domain.model.WatchlistEntry
import cn.jiangu.app.domain.model.WatchlistValidationResult
import cn.jiangu.app.domain.model.WatchlistValidator
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Explicit wire contract for public.apply_watchlist_mutation.
 *
 * Keep these DTOs in the app data layer: domain models must not depend on
 * Supabase/PostgREST naming or serialization details.
 */
@Serializable
internal data class SupabaseMutationEntryDto(
    val id: String,
    @SerialName("security_id") val securityId: String,
    val symbol: String,
    @SerialName("display_name") val displayName: String,
    val exchange: String,
    val note: String,
    @SerialName("sort_order") val sortOrder: Long
)

@Serializable
internal data class SupabaseApplyMutationRequestDto(
    @SerialName("p_operation_id") val operationId: String,
    @SerialName("p_operation") val operation: String,
    @SerialName("p_entry") val entry: SupabaseMutationEntryDto,
    @SerialName("p_base_revision") val baseRevision: Long? = null
)

@Serializable
internal data class SupabaseWatchlistEntryDto(
    val id: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("security_id") val securityId: String,
    val symbol: String,
    @SerialName("display_name") val displayName: String,
    val exchange: String,
    val note: String = "",
    @SerialName("sort_order") val sortOrder: Long = 0,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
    @SerialName("deleted_at") val deletedAt: String? = null,
    val revision: Long
)

@Serializable
internal data class SupabaseApplyMutationResponseDto(
    val outcome: String,
    @SerialName("result_revision") val resultRevision: Long? = null,
    @SerialName("current_entry") val currentEntry: SupabaseWatchlistEntryDto? = null
)

@Serializable
internal data class SupabasePullChangesRequestDto(
    @SerialName("p_after_change_id") val afterChangeId: Long,
    @SerialName("p_limit") val limit: Int
)

@Serializable
internal data class SupabaseWatchlistChangeDto(
    @SerialName("change_id") val changeId: Long,
    @SerialName("entry_id") val entryId: String,
    val revision: Long,
    val entry: SupabaseWatchlistEntryDto,
    @SerialName("changed_at") val changedAt: String
)

/** The JSON policy is explicit and shared by all Supabase wire contracts. */
internal object SupabaseWatchlistWire {
    val json: Json = Json {
        explicitNulls = false
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    fun encodeMutation(mutation: SyncMutation): String =
        json.encodeToString(mutation.toSupabaseRequest())

    fun decodeMutationResponse(payload: String): List<SupabaseApplyMutationResponseDto> =
        json.decodeFromString(payload)

    fun encodePullRequest(afterChangeId: Long, limit: Int): String {
        require(afterChangeId >= 0) { "Change cursor cannot be negative" }
        require(limit in 1..500) { "Page size must be between 1 and 500" }
        return json.encodeToString(SupabasePullChangesRequestDto(afterChangeId, limit))
    }

    fun decodeChanges(payload: String): List<SupabaseWatchlistChangeDto> =
        json.decodeFromString(payload)
}

internal fun SyncMutation.toSupabaseRequest(): SupabaseApplyMutationRequestDto {
    val security = entry.security
    return SupabaseApplyMutationRequestDto(
        operationId = operationId.toString(),
        operation = when (operation) {
            SyncOperationType.UPSERT -> "UPSERT"
            SyncOperationType.DELETE -> "DELETE"
        },
        entry = SupabaseMutationEntryDto(
            id = entry.id.toString(),
            securityId = security.id.value,
            symbol = security.symbol,
            displayName = security.name,
            exchange = security.exchange.name,
            note = entry.note,
            sortOrder = entry.sortOrder
        ),
        baseRevision = baseRemoteRevision
    )
}

/**
 * A response is accepted only when it belongs to the already-bound account.
 * This check is intentionally performed before the record reaches persistence.
 */
internal fun SupabaseWatchlistEntryDto.toDomain(expectedAccountId: UUID): WatchlistEntry {
    require(userId == expectedAccountId.toString()) {
        "Supabase entry owner does not match the bound workspace account"
    }

    val mapped = WatchlistEntry(
        id = UUID.fromString(id),
        security = Security(
            id = SecurityId(securityId),
            symbol = symbol,
            name = displayName,
            exchange = Exchange.valueOf(exchange),
            board = null
        ),
        note = note,
        sortOrder = sortOrder,
        createdAt = Instant.parse(createdAt),
        updatedAt = Instant.parse(updatedAt),
        deletedAt = deletedAt?.let(Instant::parse),
        remoteRevision = revision
    )
    require(WatchlistValidator.validateEntry(mapped) == WatchlistValidationResult.Valid) {
        "Supabase entry violates the local watchlist domain contract"
    }
    return mapped
}


/** Validate the envelope against its embedded snapshot before cursor application. */
internal fun SupabaseWatchlistChangeDto.toDomain(expectedAccountId: UUID): RemoteWatchlistChange {
    require(changeId > 0L) { "Change-feed IDs must be positive" }
    val mappedEntry = entry.toDomain(expectedAccountId)
    val mappedEntryId = UUID.fromString(entryId)
    require(mappedEntryId == mappedEntry.id) {
        "Change-feed entry ID does not match its embedded snapshot"
    }
    require(revision == mappedEntry.remoteRevision) {
        "Change-feed revision does not match its embedded snapshot"
    }
    Instant.parse(changedAt) // Reject malformed server timestamps at the boundary.
    return RemoteWatchlistChange(
        changeId = changeId,
        entryId = mappedEntryId,
        revision = revision,
        entry = mappedEntry
    )
}
