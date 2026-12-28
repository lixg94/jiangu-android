package cn.jiangu.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasRole
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNode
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
        composeRule.onNodeWithText("行情").assertIsSelected()
        listOf("行情", "选股", "策略", "自选", "我的").forEach { label ->
            composeRule.onNodeWithText(label).assertIsDisplayed()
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
            composeRule.onNode(hasText(tab) and hasRole(Role.Tab)).performClick()
            composeRule.onNodeWithText(screenContent).assertIsDisplayed()
            composeRule.onNode(hasText(selectedTab) and hasRole(Role.Tab)).assertIsSelected()
        }
    }
}
