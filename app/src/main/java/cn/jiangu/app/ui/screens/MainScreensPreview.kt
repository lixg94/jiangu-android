package cn.jiangu.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import cn.jiangu.core.designsystem.theme.JianguTheme

private const val PHONE_PREVIEW = "spec:width=393dp,height=852dp,dpi=440"

@Preview(name = "Market", device = PHONE_PREVIEW, showBackground = true, showSystemUi = true)
@Composable
private fun MarketScreenPreview() {
    JianguTheme { MarketScreen() }
}

@Preview(name = "Screening", device = PHONE_PREVIEW, showBackground = true, showSystemUi = true)
@Composable
private fun ScreeningScreenPreview() {
    JianguTheme { ScreeningScreen() }
}

@Preview(name = "Strategy", device = PHONE_PREVIEW, showBackground = true, showSystemUi = true)
@Composable
private fun StrategyScreenPreview() {
    JianguTheme { StrategyScreen() }
}

@Preview(name = "Watchlist", device = PHONE_PREVIEW, showBackground = true, showSystemUi = true)
@Composable
private fun WatchlistScreenPreview() {
    JianguTheme { WatchlistScreen() }
}

@Preview(name = "Settings", device = PHONE_PREVIEW, showBackground = true, showSystemUi = true)
@Composable
private fun SettingsScreenPreview() {
    JianguTheme { SettingsScreen() }
}

@Preview(name = "Security detail", device = PHONE_PREVIEW, showBackground = true, showSystemUi = true)
@Composable
private fun SecurityDetailScreenPreview() {
    JianguTheme {
        SecurityDetailScreen(
            securityId = "600000.SH",
            onBack = {}
        )
    }
}
