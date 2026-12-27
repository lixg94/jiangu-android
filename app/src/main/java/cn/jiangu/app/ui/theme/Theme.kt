package cn.jiangu.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val JianguColors = lightColorScheme()

@Composable
fun JianguTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = JianguColors, content = content)
}
