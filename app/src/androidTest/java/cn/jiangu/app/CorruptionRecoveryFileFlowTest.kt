package cn.jiangu.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.jiangu.app.ui.JianguApp
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CorruptionRecoveryFileFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectingBackupPreviewsItAndCancelDoesNotStartRecovery() {
        val json = """{"format":"jiangu-watchlist-backup","version":1,"entries":[]}"""
        val file = createBackupFile(json)
        val picker = FakeRecoveryDocumentPicker(Uri.fromFile(file))
        val previewCalls = AtomicInteger()
        val recoveryCalls = AtomicInteger()
        val finishedCalls = AtomicInteger()
        val receivedJson = AtomicReference<String?>()

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker.owner) {
                JianguApp(
                    corruptionStatus = recoveryFailedStatus(),
                    onPreviewCorruptionRecovery = { selectedJson ->
                        receivedJson.set(selectedJson)
                        previewCalls.incrementAndGet()
                        WatchlistCorruptionRecoveryPreview(
                            createdAt = "2026-12-31T08:00:00Z",
                            entryCount = 0,
                            contentSha256 = "preview-sha"
                        )
                    },
                    onRecoverFromCorruptionBackup = { _, _ ->
                        recoveryCalls.incrementAndGet()
                        "unexpected"
                    },
                    onRecoveryFinished = { finishedCalls.incrementAndGet() }
                )
            }
        }

        composeRule.onNodeWithText("选择备份并恢复数据库").performClick()
        composeRule.waitUntil(5_000) { previewCalls.get() == 1 }

        assertEquals(1, picker.launchCount.get())
        assertEquals(json, receivedJson.get())
        composeRule.onNodeWithText("确认从备份恢复本地数据库？").assertIsDisplayed()
        composeRule.onNodeWithText("备份时间：2026-12-31T08:00:00Z", substring = true).assertExists()

        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()
        assertEquals(0, recoveryCalls.get())
        assertEquals(0, finishedCalls.get())
        file.delete()
    }

    @Test
    fun explicitConfirmationPassesExactSelectedJsonToRecoveryAndRefreshesStatus() {
        val json = """{"format":"jiangu-watchlist-backup","version":1,"entries":[{"securityId":"600000"}]}"""
        val file = createBackupFile(json)
        val picker = FakeRecoveryDocumentPicker(Uri.fromFile(file))
        val preview = WatchlistCorruptionRecoveryPreview(
            createdAt = "2026-12-31T08:00:00Z",
            entryCount = 1,
            contentSha256 = "preview-sha"
        )
        val previewCalls = AtomicInteger()
        val recoveryCalls = AtomicInteger()
        val finishedCalls = AtomicInteger()
        val receivedJson = AtomicReference<String?>()
        val receivedPreview = AtomicReference<WatchlistCorruptionRecoveryPreview?>()

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker.owner) {
                JianguApp(
                    corruptionStatus = recoveryFailedStatus(),
                    onPreviewCorruptionRecovery = {
                        previewCalls.incrementAndGet()
                        preview
                    },
                    onRecoverFromCorruptionBackup = { selectedPreview, selectedJson ->
                        recoveryCalls.incrementAndGet()
                        receivedPreview.set(selectedPreview)
                        receivedJson.set(selectedJson)
                        "official-db-sha"
                    },
                    onRecoveryFinished = { finishedCalls.incrementAndGet() }
                )
            }
        }

        composeRule.onNodeWithText("选择备份并恢复数据库").performClick()
        composeRule.waitUntil(5_000) { previewCalls.get() == 1 }
        composeRule.onNodeWithText("确认恢复并替换").performClick()
        composeRule.waitUntil(5_000) { recoveryCalls.get() == 1 && finishedCalls.get() == 1 }

        assertEquals(1, picker.launchCount.get())
        assertEquals(json, receivedJson.get())
        assertEquals(preview, receivedPreview.get())
        composeRule.onNodeWithText(
            "恢复完成，正式数据库 SHA-256：official-db-sha"
        ).assertIsDisplayed()
        file.delete()
    }

    @Test
    fun failedRecoveryKeepsConfirmationOpenAndAllowsSuccessfulRetry() {
        val json = """{"format":"jiangu-watchlist-backup","version":1,"entries":[]}"""
        val file = createBackupFile(json)
        val picker = FakeRecoveryDocumentPicker(Uri.fromFile(file))
        val recoveryCalls = AtomicInteger()
        val finishedCalls = AtomicInteger()

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker.owner) {
                JianguApp(
                    corruptionStatus = recoveryFailedStatus(),
                    onPreviewCorruptionRecovery = {
                        WatchlistCorruptionRecoveryPreview(
                            createdAt = "2026-12-31T08:00:00Z",
                            entryCount = 0,
                            contentSha256 = "preview-sha"
                        )
                    },
                    onRecoverFromCorruptionBackup = { _, _ ->
                        if (recoveryCalls.incrementAndGet() == 1) {
                            throw IllegalStateException("injected promotion failure")
                        }
                        "official-db-sha-after-retry"
                    },
                    onRecoveryFinished = { finishedCalls.incrementAndGet() }
                )
            }
        }

        composeRule.onNodeWithText("选择备份并恢复数据库").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("确认从备份恢复本地数据库？")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("确认恢复并替换").performClick()
        composeRule.waitUntil(5_000) { recoveryCalls.get() == 1 }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("恢复未完成：injected promotion failure", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        // A failed attempt must leave the selected backup and confirmation dialog available.
        composeRule.onNodeWithText("确认从备份恢复本地数据库？").assertIsDisplayed()
        composeRule.onNodeWithText("确认恢复并替换").assertIsDisplayed()
        assertEquals(0, finishedCalls.get())

        composeRule.onNodeWithText("确认恢复并替换").performClick()
        composeRule.waitUntil(5_000) {
            recoveryCalls.get() == 2 && finishedCalls.get() == 1
        }

        composeRule.onNodeWithText(
            "恢复完成，正式数据库 SHA-256：official-db-sha-after-retry"
        ).assertIsDisplayed()
        assertEquals(2, recoveryCalls.get())
        assertEquals(1, finishedCalls.get())
        file.delete()
    }

    @Test
    fun oversizedSelectedBackupIsRejectedBeforePreview() {
        val file = createBackupFileOfSize(10 * 1024 * 1024 + 1)
        val picker = FakeRecoveryDocumentPicker(Uri.fromFile(file))
        val previewCalls = AtomicInteger()

        composeRule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides picker.owner) {
                JianguApp(
                    corruptionStatus = recoveryFailedStatus(),
                    onPreviewCorruptionRecovery = {
                        previewCalls.incrementAndGet()
                        error("Oversized backup must not reach preview")
                    }
                )
            }
        }

        composeRule.onNodeWithText("选择备份并恢复数据库").performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("备份文件不能超过 10 MB", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        assertEquals(1, picker.launchCount.get())
        assertEquals(0, previewCalls.get())
        composeRule.onNodeWithText("备份文件不能超过 10 MB", substring = true).assertIsDisplayed()
        file.delete()
    }

    private fun createBackupFile(content: String): File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return File.createTempFile("jiangu-recovery-", ".json", context.cacheDir).apply {
            writeText(content, Charsets.UTF_8)
        }
    }

    private fun createBackupFileOfSize(size: Int): File {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return File.createTempFile("jiangu-recovery-oversized-", ".json", context.cacheDir).apply {
            outputStream().use { output ->
                val chunk = ByteArray(8 * 1024)
                var remaining = size
                while (remaining > 0) {
                    val count = minOf(remaining, chunk.size)
                    output.write(chunk, 0, count)
                    remaining -= count
                }
            }
        }
    }

    private fun recoveryFailedStatus() = WatchlistCorruptionStatus(
        incidentId = "recovery-ui-test",
        createdAt = "2026-12-31T08:00:00Z",
        status = "recovery_failed",
        incidentDirectory = "/private/recovery-ui-test",
        failureType = "test"
    )

    private class FakeRecoveryDocumentPicker(uri: Uri) {
        val launchCount = AtomicInteger()
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry =
                object : ActivityResultRegistry() {
                    override fun <I, O> onLaunch(
                        requestCode: Int,
                        contract: ActivityResultContract<I, O>,
                        input: I,
                        options: ActivityOptionsCompat?
                    ) {
                        launchCount.incrementAndGet()
                        dispatchResult(
                            requestCode,
                            Activity.RESULT_OK,
                            Intent().setData(uri)
                        )
                    }
                }
        }
    }
}
