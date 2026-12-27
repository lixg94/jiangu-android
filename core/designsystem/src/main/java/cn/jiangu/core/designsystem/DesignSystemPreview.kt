package cn.jiangu.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.jiangu.core.designsystem.component.DataQualityBadge
import cn.jiangu.core.designsystem.component.DataQualityState
import cn.jiangu.core.designsystem.component.EmptyState
import cn.jiangu.core.designsystem.component.MarketValueText
import cn.jiangu.core.designsystem.component.PriceDirection
import cn.jiangu.core.designsystem.component.SectionHeader
import cn.jiangu.core.designsystem.theme.JianguTheme

@Preview(showBackground = true, name = "JIANGU Design System")
@Composable
private fun DesignSystemPreview() {
    JianguTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SectionHeader("市场概览", supportingText = "指数与市场宽度")
                DataQualityBadge(DataQualityState.REALTIME, "实时数据")
                DataQualityBadge(DataQualityState.MISSING, "数据未接入")
                MarketValueText("示例数值不代表真实行情", PriceDirection.NEUTRAL)
                EmptyState("暂无数据", "接入并校验数据源后展示真实行情。")
            }
        }
    }
}
