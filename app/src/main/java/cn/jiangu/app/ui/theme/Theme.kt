package cn.jiangu.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

private val JianguColors = lightColorScheme(
    primary = Color(0xFF183B56),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCEAF2),
    onPrimaryContainer = Color(0xFF102C42),
    secondary = Color(0xFF167C80),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7EFED),
    onSecondaryContainer = Color(0xFF0B393A),
    background = Color(0xFFF4F7F9),
    onBackground = Color(0xFF17232D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17232D),
    surfaceVariant = Color(0xFFE8EEF2),
    onSurfaceVariant = Color(0xFF52616B),
    outline = Color(0xFFCBD5DC),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF)
)

private val JianguShapes = Shapes(
    extraSmall = RoundedCornerShape(6),
    small = RoundedCornerShape(10),
    medium = RoundedCornerShape(14),
    large = RoundedCornerShape(18),
    extraLarge = RoundedCornerShape(24)
)

@Composable
fun JianguTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JianguColors,
        shapes = JianguShapes,
        content = content
    )
}
