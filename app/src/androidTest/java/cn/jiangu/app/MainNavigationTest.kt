package cn.jiangu.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.io.FileOutputStream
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

        // Capture the actual app screen while the instrumented test owns the foreground.
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val screenshot = UiDevice.getInstance(instrumentation).takeScreenshot()
        val output = File(instrumentation.targetContext.getExternalFilesDir(null), "jiangu-market.png")
        FileOutputStream(output).use { stream ->
            check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)) {
                "Failed to encode emulator screenshot"
            }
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
