package cn.jiangu.app

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import cn.jiangu.app.ui.CorruptionRecoveryConfirmationDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CorruptionRecoveryConfirmationDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysExactBackupMetadataAndRequiresExplicitConfirmation() {
        var confirmations = 0
        var dismissals = 0
        composeRule.setContent {
            CorruptionRecoveryConfirmationDialog(
                preview = WatchlistCorruptionRecoveryPreview(
                    createdAt = "2026-12-31T08:00:00Z",
                    entryCount = 12,
                    contentSha256 = "abc123"
                ),
                recoveryInProgress = false,
                canConfirm = true,
                onDismiss = { dismissals++ },
                onConfirm = { confirmations++ }
            )
        }

        composeRule.onNodeWithText("确认从备份恢复本地数据库？").assertIsDisplayed()
        composeRule.onNodeWithText("备份时间：2026-12-31T08:00:00Z", substring = true).assertExists()
        composeRule.onNodeWithText("将恢复自选记录：12 条。", substring = true).assertExists()
        composeRule.onNodeWithText("文件 SHA-256：abc123", substring = true).assertExists()
        assertEquals(0, confirmations)
        assertEquals(0, dismissals)

        composeRule.onNodeWithText("确认恢复并替换").performClick()
        assertEquals(1, confirmations)
        assertEquals(0, dismissals)
    }

    @Test
    fun cancelDismissesWithoutInvokingRecovery() {
        var confirmations = 0
        var dismissals = 0
        composeRule.setContent {
            CorruptionRecoveryConfirmationDialog(
                preview = WatchlistCorruptionRecoveryPreview(
                    createdAt = "2026-12-31T08:00:00Z",
                    entryCount = 0,
                    contentSha256 = "def456"
                ),
                recoveryInProgress = false,
                canConfirm = true,
                onDismiss = { dismissals++ },
                onConfirm = { confirmations++ }
            )
        }

        composeRule.onNodeWithText("取消").performClick()
        assertEquals(0, confirmations)
        assertEquals(1, dismissals)
    }
}
