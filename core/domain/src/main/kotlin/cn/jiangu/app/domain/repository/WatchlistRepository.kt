package cn.jiangu.app.domain.repository

import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.WatchlistEntry
import java.util.UUID

interface WatchlistRepository {
    /** Returns active entries in deterministic user-defined order. */
    suspend fun listActive(): List<WatchlistEntry>

    /** Creates an entry and its durable sync mutation as one local transaction. */
    suspend fun add(entry: WatchlistEntry)

    /** Updates user-authored note and queues an UPSERT atomically. */
    suspend fun updateNote(entryId: UUID, note: String)

    /** Writes a tombstone and queues a DELETE atomically. */
    suspend fun remove(entryId: UUID)

    /** Restores a locally removed entry only while its deletion is still undoable. */
    suspend fun restore(entryId: UUID)

    suspend fun findActiveBySecurityId(securityId: SecurityId): WatchlistEntry?
}