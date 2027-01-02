package cn.jiangu.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import cn.jiangu.app.domain.model.ConflictResolution
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.WatchlistConflict
import cn.jiangu.app.domain.model.WatchlistEntry
import cn.jiangu.app.ui.screens.ConflictResolutionScreen
import java.time.Instant
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ConflictResolutionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsBothSnapshotsAndRequiresExplicitConfirmationForEachChoice() {
        val now = Instant.parse("2026-12-28T10:00:00Z")
        val id = UUID.fromString("10000000-0000-0000-0000-000000000001")
        val security = Security(
            id = SecurityId("SSE:600000"),
            symbol = "600000",
            name = "浦发银行",
            exchange = Exchange.SSE
        )
        val local = WatchlistEntry(
            id = id,
            security = security,
            note = "本地研究备注",
            sortOrder = 1,
            createdAt = now.minusSeconds(3600),
            updatedAt = now,
            remoteRevision = 2
        )
        val remote = local.copy(
            note = "云端研究备注",
            sortOrder = 3,
            updatedAt = now.plusSeconds(60),
            remoteRevision = 3
        )
        val conflict = WatchlistConflict(
            accountId = UUID.fromString("20000000-0000-0000-0000-000000000002"),
            entryId = id,
            localEntry = local,
            remoteEntry = remote,
            remoteRevision = 3,
            changeId = 42,
            receivedAt = now.plusSeconds(120)
        )
        val decisions = mutableListOf<ConflictResolution>()

        composeRule.setContent {
            ConflictResolutionScreen(
                conflicts = listOf(conflict),
                onResolve = { _, decision -> decisions += decision }
            )
        }

        composeRule.onNodeWithText("本地研究备注", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("云端研究备注", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("远端版本 R3 · 变更序号 42").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("保留本地版本").performScrollTo().performClick()
        composeRule.onNodeWithText("确认保留本地版本？").assertIsDisplayed()
        assertEquals(emptyList<ConflictResolution>(), decisions)
        composeRule.onNodeWithText("再检查一下").performClick()
        assertEquals(emptyList<ConflictResolution>(), decisions)

        composeRule.onNodeWithText("采用云端版本").performScrollTo().performClick()
        composeRule.onNodeWithText("确认采用云端版本？").assertIsDisplayed()
        assertEquals(emptyList<ConflictResolution>(), decisions)
        composeRule.onNodeWithText("确认选择").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(ConflictResolution.ACCEPT_REMOTE), decisions)
        }

        composeRule.onNodeWithText("保留本地版本").performScrollTo().performClick()
        composeRule.onNodeWithText("确认选择").performClick()
        composeRule.runOnIdle {
            assertEquals(
                listOf(ConflictResolution.ACCEPT_REMOTE, ConflictResolution.KEEP_LOCAL),
                decisions
            )
        }
    }
}
