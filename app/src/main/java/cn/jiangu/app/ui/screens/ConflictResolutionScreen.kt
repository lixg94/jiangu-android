package cn.jiangu.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.jiangu.app.domain.model.ConflictResolution
import cn.jiangu.app.domain.model.WatchlistConflict

/**
 * Explicit, side-by-side conflict review. The caller owns account/session lookup and repository
 * execution; this UI never silently chooses a version or performs network work itself.
 */
@Composable
fun ConflictResolutionScreen(
    conflicts: List<WatchlistConflict>,
    onResolve: (WatchlistConflict, ConflictResolution) -> Unit,
    modifier: Modifier = Modifier
) {
    var pendingDecision by remember { mutableStateOf<Pair<WatchlistConflict, ConflictResolution>?>(null) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("同步冲突", style = MaterialTheme.typography.headlineMedium)
        Text(
            "同一条自选记录在本地和云端都发生了修改。请检查两个版本，再明确选择保留哪一个。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (conflicts.isEmpty()) {
            Text("当前没有待处理的同步冲突。", style = MaterialTheme.typography.bodyLarge)
        }
        conflicts.forEach { conflict ->
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "${conflict.localEntry.security.name}（${conflict.localEntry.security.symbol}）",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "远端版本 R${conflict.remoteRevision} · 变更序号 ${conflict.changeId}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SnapshotSection(title = "本地版本", entry = conflict.localEntry)
                    SnapshotSection(title = "云端版本", entry = conflict.remoteEntry)
                    Text(
                        "冲突接收时间：${conflict.receivedAt}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                pendingDecision = conflict to ConflictResolution.KEEP_LOCAL
                            }
                        ) {
                            Text("保留本地版本")
                        }
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                pendingDecision = conflict to ConflictResolution.ACCEPT_REMOTE
                            }
                        ) {
                            Text("采用云端版本")
                        }
                    }
                }
            }
        }
    }

    pendingDecision?.let { (conflict, resolution) ->
        val keepLocal = resolution == ConflictResolution.KEEP_LOCAL
        AlertDialog(
            onDismissRequest = { pendingDecision = null },
            title = { Text(if (keepLocal) "确认保留本地版本？" else "确认采用云端版本？") },
            text = {
                Text(
                    if (keepLocal) {
                        "将保留本地证券信息和研究备注，并以云端 R${conflict.remoteRevision} 为新的同步基准。"
                    } else {
                        "将用云端 R${conflict.remoteRevision} 替换本地内容，并丢弃这条记录尚未上传的本地修改。"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onResolve(conflict, resolution)
                    pendingDecision = null
                }) {
                    Text("确认选择")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDecision = null }) {
                    Text("再检查一下")
                }
            }
        )
    }
}

@Composable
private fun SnapshotSection(
    title: String,
    entry: cn.jiangu.app.domain.model.WatchlistEntry
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text("证券：${entry.security.name}（${entry.security.exchange}:${entry.security.symbol}）")
        Text("研究备注：${entry.note.ifBlank { "（空）" }}")
        Text("排序位置：${entry.sortOrder}")
        Text("创建时间：${entry.createdAt}")
        Text("更新时间：${entry.updatedAt}")
        Text("删除状态：${entry.deletedAt?.toString() ?: "未删除"}")
        Text("已知云端版本：${entry.remoteRevision?.toString() ?: "尚未同步"}")
    }
}
