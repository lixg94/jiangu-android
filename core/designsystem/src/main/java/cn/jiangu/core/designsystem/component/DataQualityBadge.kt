package cn.jiangu.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.jiangu.core.designsystem.theme.Negative700
import cn.jiangu.core.designsystem.theme.Positive700
import cn.jiangu.core.designsystem.theme.Warning700

enum class DataQualityState { REALTIME, DELAYED, STALE, MISSING, INVALID }

@Composable
fun DataQualityBadge(
    state: DataQualityState,
    label: String,
    modifier: Modifier = Modifier
) {
    val foreground = when (state) {
        DataQualityState.REALTIME -> Positive700
        DataQualityState.DELAYED, DataQualityState.STALE -> Warning700
        DataQualityState.MISSING, DataQualityState.INVALID -> Negative700
    }
    val background = when (state) {
        DataQualityState.REALTIME -> Color(0xFFE3F3EA)
        DataQualityState.DELAYED, DataQualityState.STALE -> Color(0xFFFFF1D6)
        DataQualityState.MISSING, DataQualityState.INVALID -> Color(0xFFFCE8E6)
    }
    Row(
        modifier = modifier
            .background(background, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .semantics { contentDescription = listOf("数据状态：$label") }
    ) {
        Text(
            text = label,
            color = foreground,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}
