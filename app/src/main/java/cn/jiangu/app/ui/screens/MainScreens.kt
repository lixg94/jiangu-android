package cn.jiangu.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.jiangu.core.designsystem.component.DataQualityBadge
import cn.jiangu.core.designsystem.component.DataQualityState
import cn.jiangu.core.designsystem.component.EmptyState
import cn.jiangu.core.designsystem.component.SectionHeader
import cn.jiangu.core.designsystem.theme.JianguSpacing
import cn.jiangu.app.data.watchlist.WatchlistDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun PageFrame(title: String, subtitle: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit = {}) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = JianguSpacing.lg, vertical = JianguSpacing.md)
    ) {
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text("市场概览", style = MaterialTheme.typography.titleMedium)
                DataQualityBadge(DataQualityState.MISSING, "数据未接入")
            }
            Spacer(Modifier.height(12.dp))
            Text("行情数据尚未接入", style = MaterialTheme.typography.bodyLarge)
            Text(
                "接入数据源并通过质量校验后，才会展示指数、涨跌家数与成交信息。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    SectionHeader("研究入口", supportingText = "数据源接入后逐步开放")
    listOf("市场宽度", "行业与概念", "数据质量").forEach { label ->
        ListItem(headlineContent = { Text(label) }, supportingContent = { Text("等待可信数据") })
    }
}

@Composable
fun ScreeningScreen(modifier: Modifier = Modifier) = PageFrame("选股", "把筛选条件变成可解释的研究结果", modifier) {
    OutlinedTextField(
        value = "",
        onValueChange = {},
        enabled = false,
        label = { Text("搜索股票 / 代码") },
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(12.dp))
    SectionHeader("策略筛选器", supportingText = "规则编辑器建设中")
    listOf("基本面条件", "技术面条件", "量价条件", "自定义因子").forEach {
        ListItem(headlineContent = { Text(it) }, supportingContent = { Text("规则编辑器建设中") })
    }
    Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("运行筛选") }
}

@Composable
fun StrategyScreen(modifier: Modifier = Modifier) = PageFrame("策略", "研究、验证，而不是自动交易", modifier) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            SectionHeader("策略实验室", supportingText = "策略定义与验证工作区")
            Text(
                "策略定义、回测引擎、样本外验证与报告将在此汇合。",
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun WatchlistScreen(modifier: Modifier = Modifier) = PageFrame("自选", "持续跟踪你的研究对象", modifier) {
    EmptyState(
        title = "还没有添加自选证券",
        description = "证券详情、分组、标签、研究笔记和跟踪状态会在此统一管理。"
    )
}

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupStatus by remember { mutableStateOf("备份文件仅包含有效自选证券和研究备注，不包含账号及云同步状态。") }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                backupStatus = "正在生成备份…"
                try {
                    withContext(Dispatchers.IO) {
                        val database = WatchlistDatabase(context)
                        val json = try {
                            database.exportBackupJson()
                        } finally {
                            database.close()
                        }
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: error("无法创建备份文件")
                        output.bufferedWriter(Charsets.UTF_8).use { writer ->
                            writer.write(json)
                        }
                    }
                    backupStatus = "备份已导出。请妥善保存文件，并确认文件可在目标位置找到。"
                } catch (error: Exception) {
                    backupStatus = "备份导出失败：${error.message ?: "未知错误"}"
                }
            }
        }
    }

    PageFrame("我的", "数据、隐私与工作台设置", modifier) {
        SectionHeader("备份与恢复", supportingText = "先提供安全的单向导出；导入将在校验与预览流程完成后开放")
        Button(
            onClick = { exportLauncher.launch("jiangu-watchlist-backup.json") },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("导出自选备份")
        }
        Text(
            backupStatus,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        listOf("数据源管理", "AI 研究助手", "隐私与安全", "诊断与日志", "关于见股").forEach {
            ListItem(headlineContent = { Text(it) })
        }
    }
}

@Composable
fun SecurityDetailScreen(
    securityId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) = PageFrame("证券详情", "跨模块研究上下文", modifier) {
    TextButton(onClick = onBack) { Text("返回") }
    SectionHeader("证券标识")
    Text(securityId, style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(12.dp))
    DataQualityBadge(DataQualityState.MISSING, "行情未接入")
    Spacer(Modifier.height(12.dp))
    Text(
        "证券详情页将汇总行情、基本资料、策略验证、自选状态与研究笔记。当前仅建立导航和页面边界。",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
