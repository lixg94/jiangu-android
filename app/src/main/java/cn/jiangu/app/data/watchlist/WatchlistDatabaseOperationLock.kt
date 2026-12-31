package cn.jiangu.app.data.watchlist

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Process-wide gate shared by ordinary database operations and recovery coordination.
 * Callers must keep the entire helper lifetime or recovery file transition inside this gate.
 */
internal object WatchlistDatabaseOperationLock {
    private val lock = ReentrantLock(true)

    fun <T> withLock(block: () -> T): T = lock.withLock(block)
}
