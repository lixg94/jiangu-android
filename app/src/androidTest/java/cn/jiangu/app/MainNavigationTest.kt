package cn.jiangu.app

import androidx.compose.ui.test.assertIsDisplayed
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
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
    }

    @Test
    fun switchingPrimaryTabsShowsTheExpectedScreen() {
        composeRule.onNodeWithText("选股").performClick()
        composeRule.onNodeWithText("把筛选条件变成可解释的研究结果").assertIsDisplayed()

        composeRule.onNodeWithText("策略").performClick()
        composeRule.onNodeWithText("研究、验证，而不是自动交易").assertIsDisplayed()

        composeRule.onNodeWithText("行情").performClick()
        composeRule.onNodeWithText("市场概览").assertIsDisplayed()
    }
}
