package cn.jiangu.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import android.content.ContentValues
import android.provider.MediaStore
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Column
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.jiangu.app.ui.JianguApp
import cn.jiangu.app.data.watchlist.WatchlistDatabase
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.app.domain.model.Security
import cn.jiangu.app.domain.model.SecurityId
import cn.jiangu.app.domain.model.WatchlistEntry
import java.time.Instant
import java.util.UUID
import cn.jiangu.app.ui.RecoverySuccessFeedback
import org.junit.Rule
import org.junit.Assert.assertEquals
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainNavigationTest {

    private fun captureVisualState(name: String, rootIndex: Int = 0) {
        // Dialogs are rendered in a separate Compose window/root. Capture that
        // root explicitly for modal states instead of the underlying activity.
        // MediaStore survives the instrumentation uninstall that clears
        // app-specific external files, so CI can pull the screenshots after.
        composeRule.waitForIdle()
        val bitmap = composeRule.onAllNodes(isRoot()).get(rootIndex).captureToImage().asAndroidBitmap()
        val resolver = composeRule.activity.contentResolver
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        resolver.delete(
            collection,
            "${MediaStore.Images.Media.DISPLAY_NAME} = ? AND ${MediaStore.Images.Media.RELATIVE_PATH} = ?",
            arrayOf("$name.png", "Pictures/visual-qa/"),
        )
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/visual-qa")
        }
        val uri = requireNotNull(resolver.insert(collection, values))
        requireNotNull(resolver.openOutputStream(uri)).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun startsOnMarketAndShowsFivePrimaryTabs() {
        composeRule.onNodeWithText("市场概览").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_行情").assertIsSelected()
        listOf("行情", "选股", "策略", "自选", "我的").forEach { label ->
            composeRule.onNodeWithTag("nav_$label").assertIsDisplayed()
        }
    }

    @Test
    fun androidBackReturnsToMarketAfterSwitchingTabs() {
        composeRule.onNodeWithTag("nav_选股").performClick()
        composeRule.onNodeWithText("把筛选条件变成可解释的研究结果").assertIsDisplayed()
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("市场概览").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_行情").assertIsSelected()
    }

    @Test
    fun switchingAwayAndBackRestoresTheSelectedTabDestination() {
        composeRule.onNodeWithTag("nav_策略").performClick()
        composeRule.onNodeWithText("研究、验证，而不是自动交易").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_选股").performClick()
        composeRule.onNodeWithText("把筛选条件变成可解释的研究结果").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_策略").performClick()
        composeRule.onNodeWithText("研究、验证，而不是自动交易").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_策略").assertIsSelected()
    }

    @Test
    fun selectedTabSurvivesActivityRecreation() {
        composeRule.onNodeWithTag("nav_自选").performClick()
        // Watchlist loads asynchronously from SQLite; the empty state only
        // appears once loading finishes.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("还没有添加自选证券")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("还没有添加自选证券").assertIsDisplayed()
        composeRule.onNodeWithText("添加证券").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("添加证券后，可在此维护研究备注并持续跟踪。").assertIsDisplayed()

        composeRule.activityRule.scenario.recreate()

        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("还没有添加自选证券")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("还没有添加自选证券").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_自选").assertIsSelected()
    }

    @Test
    fun persistedDatabaseEntriesAppearAndRemainVisibleAfterActivityRecreation() {
        val entryIds = listOf(
            "10000000-0000-4000-8000-000000000101",
            "10000000-0000-4000-8000-000000000102"
        )
        val database = WatchlistDatabase(composeRule.activity)
        try {
            val raw = database.writableDatabase
            raw.delete("sync_outbox", "entry_id IN (?, ?)", entryIds.toTypedArray())
            raw.delete("watchlist_entries", "id IN (?, ?)", entryIds.toTypedArray())
            val created = Instant.parse("2027-01-01T00:00:00Z")
            val fixtures = listOf(
                WatchlistEntry(
                    id = UUID.fromString(entryIds[0]),
                    security = Security(SecurityId("SSE:666001"), "666001", "测试证券甲", Exchange.SSE, "主板"),
                    note = "持久化备注甲", sortOrder = 1, createdAt = created, updatedAt = created
                ),
                WatchlistEntry(
                    id = UUID.fromString(entryIds[1]),
                    security = Security(SecurityId("SZSE:666002"), "666002", "测试证券乙", Exchange.SZSE, "主板"),
                    note = "持久化备注乙", sortOrder = 2, createdAt = created, updatedAt = created
                )
            )
            fixtures.forEach(database::insertEntryAndOutbox)
            database.close()

            composeRule.activityRule.scenario.onActivity { it.refreshWatchlistEntries() }
            composeRule.onNodeWithTag("nav_自选").performClick()
            // refreshWatchlistEntries loads on Dispatchers.IO; wait for the async
            // result instead of asserting before it lands.
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("666001  测试证券甲", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("666001  测试证券甲", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("666002  测试证券乙", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("备注：持久化备注甲", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("备注：持久化备注乙", useUnmergedTree = true).assertIsDisplayed()
            captureVisualState("watchlist-populated")

            composeRule.onNodeWithTag("watchlist_entry_666001", useUnmergedTree = true).performClick()
            composeRule.onNodeWithTag("security_detail_id").assertIsDisplayed()
            composeRule.onNodeWithText("证券标识：SSE:666001").assertIsDisplayed()
            composeRule.onNodeWithText("证券基本资料").assertIsDisplayed()
            composeRule.onNodeWithText("测试证券甲").assertIsDisplayed()
            composeRule.onNodeWithText("交易所：上交所").assertIsDisplayed()
            composeRule.onNodeWithText("板块：主板").assertIsDisplayed()
            composeRule.onNodeWithText("个人研究备注").assertIsDisplayed()
            composeRule.onNodeWithTag("security_detail_note").assertIsDisplayed()
            composeRule.onNodeWithText("持久化备注甲").assertIsDisplayed()
            captureVisualState("security-detail")
            composeRule.onNodeWithTag("security_detail_edit_note").performClick()
            composeRule.onNodeWithTag("security_detail_note_input").assertIsDisplayed()
            captureVisualState("note-edit-dialog", rootIndex = 1)
            composeRule.onNodeWithTag("security_detail_note_input").performTextClearance()
            composeRule.onNodeWithTag("security_detail_note_input").performTextInput("详情页直接编辑后的备注")
            composeRule.onNodeWithTag("security_detail_note_save").performClick()
            // Save runs on Dispatchers.IO; the input field itself contains the
            // new text, so also wait for the editor dialog to close.
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("security_detail_note_input")
                    .fetchSemanticsNodes().isEmpty() &&
                    composeRule.onAllNodesWithText("详情页直接编辑后的备注")
                        .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("security_detail_note").assertIsDisplayed()
            composeRule.onNodeWithText("详情页直接编辑后的备注").assertIsDisplayed()

            // Pasted text is capped at 2,000 characters while typing, not only
            // rejected later when the user presses Save.
            composeRule.onNodeWithTag("security_detail_edit_note").performClick()
            composeRule.onNodeWithTag("security_detail_note_input").performTextClearance()
            composeRule.onNodeWithTag("security_detail_note_input").performTextInput("A".repeat(2_001))
            assertEquals(
                "A".repeat(2_000),
                composeRule.onNodeWithTag("security_detail_note_input")
                    .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
            )
            // Cancel instead of saving: a 2,000-char note would push the
            // rest of the list off screen for the assertions below.
            composeRule.onNodeWithText("取消").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("security_detail_note_input")
                    .fetchSemanticsNodes().isEmpty()
            }

            composeRule.onNodeWithTag("security_detail_back").performClick()
            composeRule.onNodeWithText("666001  测试证券甲", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("备注：详情页直接编辑后的备注", useUnmergedTree = true).assertIsDisplayed()

            composeRule.activityRule.scenario.recreate()
            composeRule.waitForIdle()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("666001  测试证券甲", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("666001  测试证券甲", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("666002  测试证券乙", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("备注：详情页直接编辑后的备注", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("备注：持久化备注乙", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            runCatching { database.close() }
            composeRule.activityRule.scenario.onActivity { activity ->
                val cleanup = WatchlistDatabase(activity)
                val raw = cleanup.writableDatabase
                raw.delete("sync_outbox", "entry_id IN (?, ?)", entryIds.toTypedArray())
                raw.delete("watchlist_entries", "id IN (?, ?)", entryIds.toTypedArray())
                cleanup.close()
                activity.refreshWatchlistEntries()
            }
        }
    }

    @Test
    fun watchlistCanAddEditRemoveAndUndoUsingDurableDatabase() {
        val securityId = "SSE:666003"
        val database = WatchlistDatabase(composeRule.activity)
        try {
            val raw = database.writableDatabase
            raw.delete("sync_outbox", "entry_id IN (SELECT id FROM watchlist_entries WHERE security_id = ?)", arrayOf(securityId))
            raw.delete("watchlist_entries", "security_id = ?", arrayOf(securityId))
            database.close()

            composeRule.activityRule.scenario.onActivity { it.refreshWatchlistEntries() }
            composeRule.onNodeWithTag("nav_自选").performClick()
            composeRule.onNodeWithTag("watchlist_add_button").performClick()
            composeRule.onNodeWithTag("watchlist_add_symbol").performTextInput("666003")
            composeRule.onNodeWithTag("watchlist_add_name").performTextInput("交互测试证券")
            composeRule.onNodeWithTag("watchlist_add_confirm").performClick()

            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("666003  交互测试证券", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("666003  交互测试证券", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("watchlist_note_button_666003").performClick()
            composeRule.onNodeWithTag("watchlist_note_input").performTextInput("可持久化研究备注")
            composeRule.onNodeWithTag("watchlist_note_confirm").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("备注：可持久化研究备注", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("备注：可持久化研究备注", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("watchlist_note_button_666003").performClick()
            composeRule.onNodeWithTag("watchlist_note_input").performTextClearance()
            composeRule.onNodeWithTag("watchlist_note_input").performTextInput("B".repeat(2_001))
            assertEquals(
                "B".repeat(2_000),
                composeRule.onNodeWithTag("watchlist_note_input")
                    .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
            )
            composeRule.onNodeWithText("取消").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("watchlist_note_input")
                    .fetchSemanticsNodes().isEmpty()
            }

            composeRule.onNodeWithTag("watchlist_remove_button_666003").performClick()
            composeRule.onNodeWithTag("watchlist_remove_confirm").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("watchlist_undo_button").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("watchlist_undo_button").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("666003  交互测试证券", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("备注：可持久化研究备注", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            runCatching { database.close() }
            composeRule.activityRule.scenario.onActivity { activity ->
                val cleanup = WatchlistDatabase(activity)
                val raw = cleanup.writableDatabase
                raw.delete("sync_outbox", "entry_id IN (SELECT id FROM watchlist_entries WHERE security_id = ?)", arrayOf(securityId))
                raw.delete("watchlist_entries", "security_id = ?", arrayOf(securityId))
                cleanup.close()
                activity.refreshWatchlistEntries()
            }
            // Let the async refresh finish before the rule destroys the
            // activity; disposing the composition while the IO reload
            // resumes corrupts the slot table (seen in CI #744/#750).
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("666003  交互测试证券", useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            }
            composeRule.waitForIdle()
        }
    }

    @Test
    fun longWatchlistNoteCanExpandAndCollapseWithoutAffectingDetailsAction() {
        val securityId = "SSE:666004"
        val entryId = UUID.fromString("10000000-0000-4000-8000-000000000104")
        val database = WatchlistDatabase(composeRule.activity)
        try {
            val raw = database.writableDatabase
            raw.delete("sync_outbox", "entry_id = ?", arrayOf(entryId.toString()))
            raw.delete("watchlist_entries", "id = ?", arrayOf(entryId.toString()))
            val created = Instant.parse("2027-01-01T00:00:00Z")
            database.insertEntryAndOutbox(
                WatchlistEntry(
                    id = entryId,
                    security = Security(SecurityId(securityId), "666004", "长备注测试证券", Exchange.SSE, "主板"),
                    note = "L".repeat(2_000),
                    sortOrder = 1,
                    createdAt = created,
                    updatedAt = created
                )
            )
            database.close()

            composeRule.activityRule.scenario.onActivity { it.refreshWatchlistEntries() }
            composeRule.onNodeWithTag("nav_自选").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithTag("watchlist_note_666004").fetchSemanticsNodes().isNotEmpty()
            }

            composeRule.onNodeWithTag("watchlist_note_666004").assertIsDisplayed()
            val noteToggle = composeRule.onNodeWithTag("watchlist_note_expand_666004")
            noteToggle.assertIsDisplayed()
            composeRule.onNodeWithText("展开备注").assertIsDisplayed()
            noteToggle.performClick()
            composeRule.onNodeWithText("收起备注").assertIsDisplayed()
            noteToggle.performScrollTo().assertIsDisplayed()
            noteToggle.performClick()
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("展开备注").fetchSemanticsNodes().isNotEmpty()
            }

            // A duplicate-symbol error is associated with the symbol field.
            composeRule.onNodeWithTag("watchlist_add_button").performClick()
            composeRule.onNodeWithTag("watchlist_add_symbol").performTextInput("666004")
            composeRule.onNodeWithTag("watchlist_add_name").performTextInput("重复证券")
            composeRule.onNodeWithTag("watchlist_add_confirm").performClick()
            // Duplicate check runs on Dispatchers.IO; wait for the error.
            composeRule.waitUntil(timeoutMillis = 10_000) {
                composeRule.onAllNodesWithText("该证券已在自选列表中")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("该证券已在自选列表中").assertIsDisplayed()
            composeRule.onNodeWithTag("watchlist_add_error").performScrollTo().assertIsDisplayed()
            captureVisualState("watchlist-validation-error", rootIndex = 1)
            composeRule.onNodeWithText("取消").performClick()

            // The details action remains separately clickable; expanding the
            // note does not affect navigation to the details page.
            composeRule.onNodeWithTag("watchlist_entry_666004", useUnmergedTree = true).performClick()
            composeRule.onNodeWithText("证券基本资料").assertIsDisplayed()
            composeRule.onNodeWithText("长备注测试证券").assertIsDisplayed()
        } finally {
            runCatching { database.close() }
            composeRule.activityRule.scenario.onActivity { activity ->
                val cleanup = WatchlistDatabase(activity)
                val raw = cleanup.writableDatabase
                raw.delete("sync_outbox", "entry_id = ?", arrayOf(entryId.toString()))
                raw.delete("watchlist_entries", "id = ?", arrayOf(entryId.toString()))
                cleanup.close()
                activity.refreshWatchlistEntries()
            }
        }
    }

    @Test
    fun addDialogValidationErrorDoesNotRemainOnWatchlistPageAfterCancel() {
        composeRule.onNodeWithTag("nav_自选").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("watchlist_add_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("watchlist_add_button").performClick()
        composeRule.onNodeWithTag("watchlist_add_symbol").performTextInput("12345")
        composeRule.onNodeWithTag("watchlist_add_confirm").performClick()
        composeRule.onNodeWithText("证券代码必须为 6 位数字").assertIsDisplayed()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.onNodeWithTag("watchlist_add_error").assertDoesNotExist()
        composeRule.onNodeWithTag("watchlist_action_error").assertDoesNotExist()
    }

    @Test
    fun quarantineMarkerIsRefreshedWhenActivityReturnsToForeground() {
        val scenario = composeRule.activityRule.scenario
        val markerName = "jiangu-local.db.corruption-incident.json"
        try {
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.onActivity { activity ->
                java.io.File(activity.noBackupFilesDir, markerName).writeText(
                    """{"incidentId":"resume-test","createdAt":"2026-12-30T00:00:00Z","status":"preserved","incidentDirectory":"/private/resume-test"}"""
                )
            }
            scenario.moveToState(Lifecycle.State.RESUMED)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("本地数据已隔离，暂不可读写").assertIsDisplayed()
            composeRule.onNodeWithText("验证事故副本").assertIsDisplayed()
        } finally {
            scenario.onActivity { activity ->
                java.io.File(activity.noBackupFilesDir, markerName).delete()
            }
        }
    }

    @Test
    fun everyPrimaryTabNavigatesToItsOwnScreenAndUpdatesSelection() {
        val destinations = listOf(
            Triple("选股", "把筛选条件变成可解释的研究结果", "选股"),
            Triple("策略", "研究、验证，而不是自动交易", "策略"),
            Triple("自选", "还没有添加自选证券", "自选"),
            Triple("我的", "数据、隐私与工作台设置", "我的"),
            Triple("行情", "市场概览", "行情")
        )

        destinations.forEach { (tab, screenContent, selectedTab) ->
            composeRule.onNodeWithTag("nav_$tab").performClick()
            composeRule.onNodeWithText(screenContent).assertIsDisplayed()
            composeRule.onNodeWithTag("nav_$selectedTab").assertIsSelected()
        }
    }
}

@RunWith(AndroidJUnit4::class)
class IncidentVerificationTest {

    @get:Rule
    val incidentRule = createComposeRule()

    @Test
    fun preservedIncidentCanBeVerifiedFromTheQuarantineNotice() {
        val verificationCalls = AtomicInteger()
        incidentRule.setContent {
            JianguApp(
                corruptionStatus = WatchlistCorruptionStatus(
                    incidentId = "incident-test",
                    createdAt = "2026-12-30T00:00:00Z",
                    status = "preserved",
                    incidentDirectory = "/private/incident",
                    failureType = null
                ),
                onVerifyCorruptionIncidentCopy = {
                    verificationCalls.incrementAndGet()
                    WatchlistIncidentVerification(true, null, 3)
                }
            )
        }

        incidentRule.onNodeWithText("本地数据已隔离，暂不可读写").assertIsDisplayed()
        assertEquals(0, incidentRule.onAllNodesWithText("选择备份并恢复数据库").fetchSemanticsNodes().size)
        incidentRule.onNodeWithText("验证事故副本").performClick()
        incidentRule.waitUntil(timeoutMillis = 5_000) { verificationCalls.get() == 1 }
        incidentRule.onNodeWithText(
            "事故副本已验证：3 个文件的长度与 SHA-256 校验通过。"
        ).assertIsDisplayed()
        incidentRule.onNodeWithText("选择备份并恢复数据库").assertIsDisplayed()
    }

    @Test
    fun failedIncidentVerificationKeepsDatabaseQuarantineVisible() {
        incidentRule.setContent {
            JianguApp(
                corruptionStatus = WatchlistCorruptionStatus(
                    incidentId = "incident-test",
                    createdAt = null,
                    status = "preserved",
                    incidentDirectory = "/private/incident",
                    failureType = null
                ),
                onVerifyCorruptionIncidentCopy = {
                    WatchlistIncidentVerification(false, "incident_copy_checksum_mismatch", 0)
                }
            )
        }

        incidentRule.onNodeWithText("选择备份并恢复数据库").assertDoesNotExist()
        incidentRule.onNodeWithText("验证事故副本").performClick()
        incidentRule.onNodeWithText(
            "副本验证失败：incident_copy_checksum_mismatch。数据库继续保持隔离。"
        ).assertIsDisplayed()
        incidentRule.onNodeWithText("选择备份并恢复数据库").assertDoesNotExist()
        incidentRule.onNodeWithText("本地数据已隔离，暂不可读写").assertIsDisplayed()
    }

    @Test
    fun recoverySuccessDigestRemainsVisibleAfterQuarantineIsRetired() {
        val digestMessage = "恢复完成，正式数据库 SHA-256：aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        incidentRule.setContent {
            val snackbarHostState = remember { SnackbarHostState() }
            Column {
                RecoverySuccessFeedback(
                    recoveryMessage = digestMessage,
                    corruptionStatus = null,
                    snackbarHostState = snackbarHostState
                )
                SnackbarHost(hostState = snackbarHostState)
            }
        }

        incidentRule.waitUntil(timeoutMillis = 5_000) {
            incidentRule.onAllNodesWithText(digestMessage).fetchSemanticsNodes().isNotEmpty()
        }
        incidentRule.onNodeWithText(digestMessage).assertIsDisplayed()
        incidentRule.onNodeWithText("本地数据已隔离，暂不可读写").assertDoesNotExist()
    }

}
