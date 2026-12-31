package cn.jiangu.app.data.watchlist

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class WatchlistDatabaseOperationLockTest {
    @Test
    fun ordinaryAndRecoveryCriticalSectionsAreSerializedAcrossThreads() {
        val executor = Executors.newFixedThreadPool(2)
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val secondEntered = CountDownLatch(1)
        try {
            val first = executor.submit {
                WatchlistDatabaseOperationLock.withLock {
                    firstEntered.countDown()
                    check(releaseFirst.await(3, TimeUnit.SECONDS))
                }
            }
            assertTrue(firstEntered.await(2, TimeUnit.SECONDS))

            val second = executor.submit {
                WatchlistDatabaseOperationLock.withLock {
                    secondEntered.countDown()
                }
            }

            assertFalse(secondEntered.await(200, TimeUnit.MILLISECONDS))
            releaseFirst.countDown()
            first.get(2, TimeUnit.SECONDS)
            second.get(2, TimeUnit.SECONDS)
            assertTrue(secondEntered.await(1, TimeUnit.SECONDS))
        } finally {
            releaseFirst.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun lockIsReentrantForNestedContainerAndCoordinatorOperations() {
        val completed = WatchlistDatabaseOperationLock.withLock {
            WatchlistDatabaseOperationLock.withLock { true }
        }
        assertTrue(completed)
    }
}
