package cn.jiangu.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val JianguColors = lightColorScheme(
    primary = Navy700,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFDCEAF2),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF102C42),
    secondary = Teal700,
    onSecondary = androidx.compose.ui.graphics.Color.White,
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFFD7EFED),
    onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFF0B393A),
    background = Canvas50,
    onBackground = Ink900,
    surface = androidx.compose.ui.graphics.Color.White,
    onSurface = Ink900,
    surfaceVariant = SurfaceVariant100,
    onSurfaceVariant = Muted600,
    outline = Outline200,
    error = Negative700,
    onError = androidx.compose.ui.graphics.Color.White
)

@Composable
fun JianguTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JianguColors,
        shapes = JianguShapes,
        content = content
    )
}
