package cn.jiangu.core.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import cn.jiangu.core.designsystem.theme.Negative700
import cn.jiangu.core.designsystem.theme.Positive700

enum class PriceDirection { UP, DOWN, NEUTRAL }

@Composable
fun MarketValueText(
    value: String,
    direction: PriceDirection,
    modifier: Modifier = Modifier
) {
    val color = when (direction) {
        PriceDirection.UP -> Positive700
        PriceDirection.DOWN -> Negative700
        PriceDirection.NEUTRAL -> MaterialTheme.colorScheme.onSurface
    }
    Text(
        text = value,
        modifier = modifier,
        color = color,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold
    )
}
