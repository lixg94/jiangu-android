package cn.jiangu.app.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector
import cn.jiangu.app.ui.screens.*

private enum class MainDestination(val label: String, val icon: ImageVector) {
    Market("行情", Icons.Outlined.ShowChart),
    Screening("选股", Icons.Outlined.FilterAlt),
    Strategy("策略", Icons.Outlined.Tune),
    Watchlist("自选", Icons.Outlined.Bookmarks),
    Settings("我的", Icons.Outlined.Person)
}

@Composable
fun JianguApp() {
    var selected by rememberSaveable { mutableStateOf(MainDestination.Market) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                MainDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = selected == destination,
                        onClick = { selected = destination },
                        icon = { Icon(destination.icon, contentDescription = destination.label) },
                        label = { Text(destination.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        when (selected) {
            MainDestination.Market -> MarketScreen(Modifier.padding(innerPadding))
            MainDestination.Screening -> ScreeningScreen(Modifier.padding(innerPadding))
            MainDestination.Strategy -> StrategyScreen(Modifier.padding(innerPadding))
            MainDestination.Watchlist -> WatchlistScreen(Modifier.padding(innerPadding))
            MainDestination.Settings -> SettingsScreen(Modifier.padding(innerPadding))
        }
    }
}
