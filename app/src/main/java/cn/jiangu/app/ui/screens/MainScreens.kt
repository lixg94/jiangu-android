package cn.jiangu.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
private fun PageFrame(title: String, subtitle: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit = {}) {
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        content()
    }
}

@Composable
fun MarketScreen(modifier: Modifier = Modifier) = PageFrame("市场", "A 股研究，从可信数据开始", modifier) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("市场概览", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Text("行情数据尚未接入", style = MaterialTheme.typography.bodyLarge)
            Text("接入数据源并通过质量校验后，才会展示指数、涨跌家数与成交信息。", style = MaterialTheme.typography.bodySmall)
        }
    }
    Spacer(Modifier.height(16.dp))
    Text("研究入口", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    listOf("市场宽度", "行业与概念", "数据质量").forEach { label ->
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text("待接入可信数据") })
    }
}

@Composable
fun ScreeningScreen(modifier: Modifier = Modifier) = PageFrame("选股", "把筛选条件变成可解释的研究结果", modifier) {
    OutlinedTextField(value = "", onValueChange = {}, enabled = false, label = { Text("搜索股票 / 代码") }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    Text("策略筛选器", style = MaterialTheme.typography.titleMedium)
    listOf("基本面条件", "技术面条件", "量价条件", "自定义因子").forEach {
        ListItem(headlineContent = { Text(it) }, supportingContent = { Text("规则编辑器建设中") })
    }
    Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("运行筛选") }
}

@Composable
fun StrategyScreen(modifier: Modifier = Modifier) = PageFrame("策略", "研究、验证，而不是自动交易", modifier) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text("策略实验室", style = MaterialTheme.typography.titleMedium)
            Text("策略定义、回测引擎、样本外验证与报告将在此汇合。", modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun WatchlistScreen(modifier: Modifier = Modifier) = PageFrame("自选", "持续跟踪你的研究对象", modifier) {
    Text("还没有添加自选证券", style = MaterialTheme.typography.titleMedium)
    Text("证券详情、分组、标签、研究笔记和跟踪状态会在此统一管理。", style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) = PageFrame("我的", "数据、隐私与工作台设置", modifier) {
    listOf("数据源管理", "AI 研究助手", "备份与恢复", "隐私与安全", "诊断与日志", "关于见股").forEach {
        ListItem(headlineContent = { Text(it) })
    }
}
