package cn.jiangu.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import cn.jiangu.app.WatchlistCorruptionRecoveryPreview

@Composable
internal fun CorruptionRecoveryConfirmationDialog(
    preview: WatchlistCorruptionRecoveryPreview?,
    recoveryInProgress: Boolean,
    canConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("确认从备份恢复本地数据库？") },
        text = {
            Text(
                "备份时间：${preview?.createdAt ?: "未知"}\n" +
                    "将恢复自选记录：${preview?.entryCount ?: 0} 条。\n" +
                    "文件 SHA-256：${preview?.contentSha256 ?: "不可用"}\n\n" +
                    "确认后将先保存并校验当前数据库回滚副本，再创建独立恢复数据库，最后原子替换正式数据库。事故副本与回滚副本会保留。此操作不可自动撤销。",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(
                enabled = !recoveryInProgress && canConfirm && preview != null,
                onClick = onConfirm
            ) { Text(if (recoveryInProgress) "恢复中…" else "确认恢复并替换") }
        },
        dismissButton = {
            TextButton(
                enabled = !recoveryInProgress,
                onClick = onDismiss
            ) { Text("取消") }
        }
    )
}
