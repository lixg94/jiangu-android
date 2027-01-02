package cn.jiangu.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cn.jiangu.app.WatchlistBackupImportMode
import cn.jiangu.app.WatchlistListItem
import cn.jiangu.app.WatchlistBackupImportPreview
import cn.jiangu.app.WatchlistBackupImportResult
import cn.jiangu.app.domain.model.Exchange
import cn.jiangu.core.designsystem.component.DataQualityBadge
import cn.jiangu.core.designsystem.component.DataQualityState
import cn.jiangu.core.designsystem.component.EmptyState
import cn.jiangu.core.designsystem.component.SectionHeader
import cn.jiangu.core.designsystem.theme.JianguSpacing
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
    Button(
        onClick = {},
        enabled = false,
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = androidx.compose.ui.graphics.Color(0xFFDDE2E5),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) { Text("运行筛选") }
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
fun WatchlistScreen(
    entries: List<WatchlistListItem>,
    isLoading: Boolean,
    loadError: String?,
    onRefresh: () -> Unit,
    onAddEntry: (String, String, Exchange) -> Unit,
    onUpdateNote: (String, String) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onRestoreEntry: (String) -> Unit,
    onOpenSecurity: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val accessibilityView = LocalView.current
    var showAddDialog by remember { mutableStateOf(false) }
    var newSymbol by remember { mutableStateOf("") }
    var newName by remember { mutableStateOf("") }
    var newExchange by remember { mutableStateOf(Exchange.SSE) }
    var exchangeMenuExpanded by remember { mutableStateOf(false) }
    var noteTarget by remember { mutableStateOf<WatchlistListItem?>(null) }
    var noteDraft by remember { mutableStateOf("") }
    var removeTarget by remember { mutableStateOf<WatchlistListItem?>(null) }
    var recentlyRemoved by remember { mutableStateOf<WatchlistListItem?>(null) }
    var expandedNoteIds by remember { mutableStateOf(emptySet<String>()) }
    var pageActionError by remember { mutableStateOf<String?>(null) }
    var addDialogError by remember { mutableStateOf<String?>(null) }
    var noteDialogError by remember { mutableStateOf<String?>(null) }
    var removeDialogError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(addDialogError) {
        addDialogError?.let(accessibilityView::announceForAccessibility)
    }

    fun runAction(
        action: () -> Unit,
        afterSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = { pageActionError = it }
    ) {
        scope.launch {
            pageActionError = null
            try {
                withContext(Dispatchers.IO) { action() }
                afterSuccess()
                onRefresh()
            } catch (failure: Exception) {
                onFailure(failure.message ?: "操作失败，请重试")
            }
        }
    }

    PageFrame("自选", "持续跟踪你的研究对象", modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(
                onClick = {
                    newSymbol = ""
                    newName = ""
                    newExchange = Exchange.SSE
                    pageActionError = null
                    addDialogError = null
                    showAddDialog = true
                },
                modifier = Modifier.testTag("watchlist_add_button")
            ) { Text("添加证券") }
        }
        pageActionError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("watchlist_action_error").semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        recentlyRemoved?.let { removed ->
            Card(Modifier.fillMaxWidth().testTag("watchlist_undo_card")) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    Text("已删除 ${removed.symbol} ${removed.name}")
                    TextButton(
                        onClick = {
                            runAction(
                                action = { onRestoreEntry(removed.id) },
                                afterSuccess = { recentlyRemoved = null }
                            )
                        },
                        modifier = Modifier.testTag("watchlist_undo_button")
                    ) { Text("撤销") }
                }
            }
        }
        when {
            isLoading -> Text("正在加载自选…", style = MaterialTheme.typography.bodyMedium)
            loadError != null -> {
                Text(loadError, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRefresh) { Text("重新加载") }
            }
            entries.isEmpty() -> EmptyState(
                title = "还没有添加自选证券",
                description = "添加证券后，可在此维护研究备注并持续跟踪。"
            )
            else -> {
                SectionHeader("我的自选", supportingText = "共 ${entries.size} 只证券 · 数据来自本地数据库")
                entries.forEach { entry ->
                    val noteExpanded = entry.id in expandedNoteIds
                    val noteToggleFocusRequester = remember(entry.id) { FocusRequester() }
                    val noteToggleBringIntoViewRequester = remember(entry.id) { BringIntoViewRequester() }
                    var noteExpansionInitialized by remember(entry.id) { mutableStateOf(false) }
                    LaunchedEffect(noteExpanded) {
                        if (noteExpansionInitialized) {
                            // Keep the toggle above the note body (see layout below), so expanding
                            // a long note does not move the focused control out of the viewport.
                            noteToggleBringIntoViewRequester.bringIntoView()
                            noteToggleFocusRequester.requestFocus()
                            // Let TalkBack finish announcing the newly exposed note semantics
                            // before sending the state announcement, which otherwise gets cut off.
                            kotlinx.coroutines.delay(700)
                            accessibilityView.announceForAccessibility(
                                if (noteExpanded) "研究备注已展开" else "研究备注已收起"
                            )
                        } else {
                            noteExpansionInitialized = true
                        }
                    }
                    Card(modifier = Modifier.fillMaxWidth().testTag("watchlist_card_${entry.symbol}")) {
                        Column(Modifier.padding(16.dp)) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSecurity(entry.securityId) }
                                    .clearAndSetSemantics {
                                        role = Role.Button
                                        contentDescription = "${entry.symbol} ${entry.name}，${entry.exchange}，打开证券详情"
                                        testTag = "watchlist_entry_${entry.symbol}"
                                    }
                            ) {
                                Text("${entry.symbol}  ${entry.name}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    buildString {
                                        append(entry.exchange)
                                        entry.board?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (entry.note.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                if (entry.note.length > 80) {
                                    // Keep the control before the expandable body. Its position
                                    // stays stable when 2,000 characters are revealed, allowing
                                    // TalkBack linear focus to remain on the toggle.
                                    TextButton(
                                        onClick = {
                                            expandedNoteIds = if (noteExpanded) expandedNoteIds - entry.id else expandedNoteIds + entry.id
                                        },
                                        modifier = Modifier
                                            .bringIntoViewRequester(noteToggleBringIntoViewRequester)
                                            .focusRequester(noteToggleFocusRequester)
                                            .semantics {
                                                stateDescription = if (noteExpanded) "备注已展开" else "备注已收起"
                                            }
                                            .testTag("watchlist_note_expand_${entry.symbol}")
                                    ) { Text(if (noteExpanded) "收起备注" else "展开备注") }
                                }
                                Text(
                                    "备注：${entry.note}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = if (noteExpanded) Int.MAX_VALUE else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .semantics {
                                            contentDescription = if (noteExpanded) {
                                                "研究备注：${entry.note}"
                                            } else {
                                                "研究备注（已折叠）：${entry.note.take(80)}"
                                            }
                                        }
                                        .focusable()
                                        .testTag("watchlist_note_${entry.symbol}")
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = {
                                        noteTarget = entry
                                        noteDraft = entry.note
                                        noteDialogError = null
                                    },
                                    modifier = Modifier.testTag("watchlist_note_button_${entry.symbol}")
                                ) { Text("编辑备注") }
                                TextButton(
                                    onClick = { removeTarget = entry },
                                    modifier = Modifier.testTag("watchlist_remove_button_${entry.symbol}")
                                ) { Text("删除") }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                addDialogError = null
                exchangeMenuExpanded = false
            },
            title = { Text("添加自选证券") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val symbolError = addDialogError?.takeIf {
                        it == "证券代码必须为 6 位数字" || it == "该证券已在自选列表中"
                    }
                    OutlinedTextField(
                        value = newSymbol,
                        onValueChange = {
                            newSymbol = it
                            if (symbolError != null) addDialogError = null
                        },
                        label = { Text("六位证券代码") },
                        singleLine = true,
                        isError = symbolError != null,
                        supportingText = {
                            symbolError?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("watchlist_add_symbol")
                    )
                    val nameError = addDialogError?.takeIf {
                        it == "证券名称不能为空" || it == "证券名称不能超过 80 个字符"
                    }
                    OutlinedTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            if (nameError != null) addDialogError = null
                        },
                        label = { Text("证券名称") },
                        singleLine = true,
                        isError = nameError != null,
                        supportingText = {
                            nameError?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("watchlist_add_name")
                    )
                    Box {
                        OutlinedButton(
                            onClick = { exchangeMenuExpanded = true },
                            border = androidx.compose.foundation.BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("watchlist_add_exchange")
                        ) {
                            val exchangeLabel = when (newExchange) {
                                Exchange.SSE -> "上交所"
                                Exchange.SZSE -> "深交所"
                                Exchange.BSE -> "北交所"
                            }
                            Text("交易所：$exchangeLabel")
                        }
                        DropdownMenu(
                            expanded = exchangeMenuExpanded,
                            onDismissRequest = { exchangeMenuExpanded = false }
                        ) {
                            listOf(
                                Exchange.SSE to "上交所",
                                Exchange.SZSE to "深交所",
                                Exchange.BSE to "北交所"
                            ).forEach { (exchange, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        newExchange = exchange
                                        exchangeMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Text("暂不自动查询行情或证券资料；请核对代码、名称和交易所。", style = MaterialTheme.typography.bodySmall)
                    addDialogError?.takeUnless {
                        it == "证券代码必须为 6 位数字" || it == "证券名称不能为空" ||
                            it == "证券名称不能超过 80 个字符" || it == "该证券已在自选列表中"
                    }?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("watchlist_add_error").semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val symbol = newSymbol.trim()
                        val name = newName.trim()
                        when {
                            !Regex("^[0-9]{6}$").matches(symbol) -> addDialogError = "证券代码必须为 6 位数字"
                            name.isBlank() -> addDialogError = "证券名称不能为空"
                            name.length > 80 -> addDialogError = "证券名称不能超过 80 个字符"
                            else -> {
                                addDialogError = null
                                runAction(
                                    action = { onAddEntry(symbol, name, newExchange) },
                                    afterSuccess = {
                                        showAddDialog = false
                                        addDialogError = null
                                    },
                                    onFailure = { addDialogError = it }
                                )
                            }
                        }
                    },
                    modifier = Modifier.testTag("watchlist_add_confirm")
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    addDialogError = null
                    exchangeMenuExpanded = false
                }) { Text("取消") }
            }
        )
    }

    noteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = {
                noteTarget = null
                noteDialogError = null
            },
            title = { Text("编辑研究备注") },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it.take(2_000) },
                    label = { Text("研究备注（最多 2000 字）") },
                    modifier = Modifier.fillMaxWidth().testTag("watchlist_note_input")
                )
                noteDialogError?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("watchlist_note_error").semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (noteDraft.length > 2_000) {
                            noteDialogError = "研究备注不能超过 2000 个字符"
                        } else {
                            noteDialogError = null
                            runAction(
                                action = { onUpdateNote(target.id, noteDraft) },
                                afterSuccess = {
                                    noteTarget = null
                                    noteDialogError = null
                                },
                                onFailure = { noteDialogError = it }
                            )
                        }
                    },
                    modifier = Modifier.testTag("watchlist_note_confirm")
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = {
                    noteTarget = null
                    noteDialogError = null
                }) { Text("取消") }
            }
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = {
                removeTarget = null
                removeDialogError = null
            },
            title = { Text("删除自选证券？") },
            text = {
                Column {
                    Text("将从当前列表移除 ${target.symbol} ${target.name}。可以在删除提示中撤销。")
                    removeDialogError?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("watchlist_remove_error").semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        runAction(
                            action = { onRemoveEntry(target.id) },
                            afterSuccess = {
                                recentlyRemoved = target
                                removeTarget = null
                                removeDialogError = null
                            },
                            onFailure = { removeDialogError = it }
                        )
                    },
                    modifier = Modifier.testTag("watchlist_remove_confirm")
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = {
                    removeTarget = null
                    removeDialogError = null
                }) { Text("取消") }
            }
        )
    }
}

@Composable
fun SettingsScreen(
    onExportWatchlistBackup: () -> String,
    onPreviewWatchlistBackupImport: (String) -> WatchlistBackupImportPreview,
    onImportWatchlistBackup: (String, WatchlistBackupImportMode) -> WatchlistBackupImportResult,
    onWatchlistChanged: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupStatus by remember {
        mutableStateOf("备份文件仅包含有效自选证券和研究备注，不包含账号及云同步状态。JSON 文件未加密，请妥善保管。")
    }
    var pendingBackupJson by remember { mutableStateOf<String?>(null) }
    var importPreview by remember { mutableStateOf<WatchlistBackupImportPreview?>(null) }
    var showReplaceConfirmation by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                backupStatus = "正在生成备份…"
                try {
                    withContext(Dispatchers.IO) {
                        val json = onExportWatchlistBackup()
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: error("无法创建备份文件")
                        output.bufferedWriter(Charsets.UTF_8).use { writer -> writer.write(json) }
                    }
                    backupStatus = "备份已导出。请妥善保存文件，并确认文件可在目标位置找到。"
                } catch (error: Exception) {
                    backupStatus = "备份导出失败：${error.message ?: "未知错误"}"
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                backupStatus = "正在读取并校验备份…"
                try {
                    val json = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("无法读取备份文件")
                        require(bytes.size <= 10 * 1024 * 1024) { "备份文件不能超过 10 MB" }
                        bytes.toString(Charsets.UTF_8)
                    }
                    val preview = withContext(Dispatchers.IO) { onPreviewWatchlistBackupImport(json) }
                    pendingBackupJson = json
                    importPreview = preview
                    backupStatus = "备份校验通过。请检查预览并明确选择导入方式。"
                } catch (error: Exception) {
                    backupStatus = "备份导入预检失败：${error.message ?: "未知错误"}"
                }
            }
        }
    }

    val performImport: (WatchlistBackupImportMode) -> Unit = { mode ->
        val json = pendingBackupJson
        if (json != null) {
            scope.launch {
                backupStatus = "正在导入备份…"
                try {
                    val result = withContext(Dispatchers.IO) {
                        onImportWatchlistBackup(json, mode)
                    }
                    backupStatus = when (mode) {
                        WatchlistBackupImportMode.REPLACE ->
                            "替换完成：已导入 ${result.importedEntries} 条自选证券。"
                        WatchlistBackupImportMode.MERGE ->
                            "合并完成：新增 ${result.importedEntries} 条，跳过重复证券 ${result.skippedExistingSecurities} 条。"
                    }
                    pendingBackupJson = null
                    importPreview = null
                    showReplaceConfirmation = false
                    onWatchlistChanged()
                } catch (error: Exception) {
                    backupStatus = "备份导入失败，原有数据未确认改变：${error.message ?: "未知错误"}"
                }
            }
        }
    }

    PageFrame("我的", "数据、隐私与工作台设置", modifier) {
        SectionHeader("备份与恢复", supportingText = "导入前完整校验与预览；云账号绑定的工作区暂不允许导入")
        Button(
            onClick = { exportLauncher.launch("jiangu-watchlist-backup.json") },
            modifier = Modifier.fillMaxWidth()
        ) { Text("导出自选备份") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { importLauncher.launch(arrayOf("application/json")) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("选择备份文件并预览") }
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

    if (!showReplaceConfirmation) importPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = {
                importPreview = null
                pendingBackupJson = null
            },
            title = { Text("备份导入预览") },
            text = {
                Text(
                    "备份共 ${preview.totalEntries} 条；当前本地 ${preview.currentEntries} 条。\n" +
                        "按证券代码去重后，预计新增 ${preview.newEntries} 条，重复证券 ${preview.duplicateSecurities} 条。\n\n" +
                        "合并：保留本地记录，仅添加备份中的新证券。\n替换：删除当前本地自选及其未绑定同步队列，再导入备份内容。"
                )
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { performImport(WatchlistBackupImportMode.MERGE) }) {
                        Text("合并导入")
                    }
                    TextButton(onClick = { showReplaceConfirmation = true }) {
                        Text("选择替换")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    importPreview = null
                    pendingBackupJson = null
                }) { Text("取消") }
            }
        )
    }

    if (showReplaceConfirmation) {
        AlertDialog(
            onDismissRequest = { showReplaceConfirmation = false },
            title = { Text("确认替换本地自选？") },
            text = {
                Text("此操作会清空当前本地自选列表，并用备份中的 ${importPreview?.totalEntries ?: 0} 条记录替换。该操作不可自动撤销，请确认你已另行保存当前数据。")
            },
            confirmButton = {
                TextButton(onClick = { performImport(WatchlistBackupImportMode.REPLACE) }) {
                    Text("确认替换")
                }
            },
            dismissButton = {
                TextButton(onClick = { showReplaceConfirmation = false }) { Text("返回") }
            }
        )
    }
}

@Composable
fun SecurityDetailScreen(
    securityId: String,
    watchlistEntry: WatchlistListItem?,
    onBack: () -> Unit,
    onUpdateNote: (String, String) -> Unit = { _, _ -> error("研究备注更新未配置") },
    onNoteUpdated: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var showNoteEditor by remember { mutableStateOf(false) }
    var noteDraft by remember(watchlistEntry?.id, watchlistEntry?.note) {
        mutableStateOf(watchlistEntry?.note.orEmpty())
    }
    var noteSaving by remember { mutableStateOf(false) }
    var noteError by remember { mutableStateOf<String?>(null) }

    PageFrame(
    "证券详情",
    "证券资料与个人研究",
    modifier
) {
    TextButton(onClick = onBack, modifier = Modifier.testTag("security_detail_back")) {
        Text("返回")
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader("证券基本资料")
            Text(
                watchlistEntry?.name ?: "当前证券不在自选列表中",
                style = MaterialTheme.typography.titleLarge
            )
            Spacer(Modifier.height(8.dp))
            Text("证券代码：${watchlistEntry?.symbol ?: securityId.substringAfter(':', securityId)}")
            Text("证券标识：$securityId", modifier = Modifier.testTag("security_detail_id"))
            watchlistEntry?.let { entry ->
                Spacer(Modifier.height(4.dp))
                Text("交易所：${entry.exchange}")
                Text("板块：${entry.board?.takeIf(String::isNotBlank) ?: "未填写"}")
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader("行情状态")
            DataQualityBadge(DataQualityState.MISSING, "行情未接入")
            Spacer(Modifier.height(8.dp))
            Text(
                "当前没有接入可信行情数据源，价格、涨跌幅和成交信息暂不展示。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    Spacer(Modifier.height(16.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            SectionHeader("个人研究备注")
            val note = watchlistEntry?.note.orEmpty()
            if (note.isBlank()) {
                Text(
                    if (watchlistEntry == null) "该证券不在当前自选列表，暂无本地研究备注。"
                    else "还没有研究备注。可在此直接添加研究内容。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("security_detail_note"))
            }
            if (watchlistEntry != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        noteDraft = note
                        noteError = null
                        showNoteEditor = true
                    },
                    modifier = Modifier.testTag("security_detail_edit_note")
                ) { Text("编辑研究备注") }
            }
        }
    }
}

    if (showNoteEditor && watchlistEntry != null) {
        AlertDialog(
            onDismissRequest = { if (!noteSaving) showNoteEditor = false },
            title = { Text("编辑研究备注") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it.take(2_000) },
                        label = { Text("研究备注（最多 2000 字）") },
                        isError = noteError != null,
                        supportingText = {
                            noteError?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("security_detail_note_input")
                    )
                    noteError?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("security_detail_note_error").semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !noteSaving,
                    onClick = {
                        if (noteDraft.length > 2_000) {
                            noteError = "研究备注不能超过 2000 个字符"
                        } else {
                            noteSaving = true
                            noteError = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        onUpdateNote(watchlistEntry.id, noteDraft)
                                    }
                                    onNoteUpdated()
                                    showNoteEditor = false
                                } catch (failure: Exception) {
                                    noteError = failure.message ?: "保存研究备注失败，请重试"
                                } finally {
                                    noteSaving = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.testTag("security_detail_note_save")
                ) { Text(if (noteSaving) "保存中…" else "保存") }
            },
            dismissButton = {
                TextButton(
                    enabled = !noteSaving,
                    onClick = { showNoteEditor = false }
                ) { Text("取消") }
            }
        )
    }
}
