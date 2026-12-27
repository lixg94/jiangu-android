package cn.jiangu.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun startsOnMarketAndShowsFivePrimaryTabs() {
        composeRule.onNodeWithText("市场概览").assertIsDisplayed()
        listOf("行情", "选股", "策略", "自选", "我的").forEach { label ->
            composeRule.onAllNodesWithText(label).onFirst().assertIsDisplayed()
        }
    }

    @Test
    fun switchingPrimaryTabsShowsTheExpectedScreen() {
        composeRule.onAllNodesWithText("选股").filter(hasClickAction()).onFirst().performClick()
        composeRule.onNodeWithText("把筛选条件变成可解释的研究结果").assertIsDisplayed()

        composeRule.onAllNodesWithText("策略").filter(hasClickAction()).onFirst().performClick()
        composeRule.onNodeWithText("研究、验证，而不是自动交易").assertIsDisplayed()

        composeRule.onAllNodesWithText("行情").filter(hasClickAction()).onFirst().performClick()
        composeRule.onNodeWithText("市场概览").assertIsDisplayed()
    }
}
