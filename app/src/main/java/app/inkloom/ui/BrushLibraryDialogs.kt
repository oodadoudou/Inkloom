package app.inkloom.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.importer.BrushImportFailure
import app.inkloom.importer.BrushVersion
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import java.text.DateFormat
import java.util.Date

// The brush library's dialogs: import issues and versions.

@Composable
internal fun BrushImportFailuresDialog(
    failures: List<BrushImportFailure>,
    language: UiLanguage,
    onDismiss: () -> Unit,
    onRetry: (BrushImportFailure) -> Unit,
    onDelete: (BrushImportFailure) -> Unit,
    onClear: () -> Unit,
) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(language.text("Brush import issues", "笔刷导入问题")) },
        text = {
            Column(Modifier.dialogContentWidth(360.dp, 520.dp)) {
                if (failures.isEmpty()) Text(language.text("No unresolved imports.", "没有未解决的导入问题。"), color = MutedInk)
                else LazyColumn(Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(failures, key = BrushImportFailure::id) { failure ->
                        OutlinedCard {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(failure.displayName, maxLines = 2, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        if (failure.targetGroup.isNotBlank()) Text(failure.targetGroup, color = MutedInk, fontSize = 10.sp)
                                        Text(
                                            language.text(
                                                "Attempt ${failure.attemptCount} · ${formatter.format(Date(failure.lastAttemptAt))}",
                                                "第 ${failure.attemptCount} 次 · ${formatter.format(Date(failure.lastAttemptAt))}",
                                            ),
                                            color = MutedInk,
                                            fontSize = 10.sp,
                                        )
                                    }
                                    TextButton(onClick = { onRetry(failure) }) { Text(language.text("Retry", "重试")) }
                                    IconButton(onClick = { onDelete(failure) }) { Icon(InkloomIcons.Trash, language.text("Forget this issue", "移除此问题")) }
                                }
                                Text(failure.reasons.joinToString("\n"), color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                                if (failure.finalStates.isNotEmpty()) Text(failure.finalStates.joinToString(" · "), color = MutedInk, fontSize = 9.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(language.text("Done", "完成")) } },
        dismissButton = { if (failures.isNotEmpty()) TextButton(onClick = onClear) { Text(language.text("Clear all", "全部清除")) } },
    )
}

@Composable
internal fun BrushVersionHistoryDialog(
    brush: ImportedBrush,
    versions: List<BrushVersion>,
    onDismiss: () -> Unit,
    onRestore: (BrushVersion) -> Unit,
    onDelete: (BrushVersion) -> Unit,
) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Version history", "版本历史")) },
        text = {
            Column(Modifier.dialogContentWidth(340.dp, 480.dp)) {
                Text(brush.name, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                if (versions.isEmpty()) {
                    Text(tr("No previous versions", "没有历史版本"), color = MutedInk)
                } else {
                    LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(versions, key = { it.versionId }) { version ->
                            OutlinedCard {
                                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    BrushTipPreview(version.snapshot, Modifier.size(42.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(version.snapshot.name, maxLines = 1, fontSize = 13.sp)
                                        Text(formatter.format(Date(version.savedAt)), color = MutedInk, fontSize = 10.sp)
                                        Text(
                                            "${version.snapshot.defaultSize.oneDecimal()} px · ${(version.snapshot.defaultOpacity * 100f).toInt()}% ${tr("opacity", "不透明度")} · ${version.snapshot.spacing.oneDecimal()} ${tr("spacing", "间距")}",
                                            color = MutedInk,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                        )
                                    }
                                    TextButton(onClick = { onRestore(version) }) { Text(tr("Restore", "恢复")) }
                                    IconButton(onClick = { onDelete(version) }) { Icon(InkloomIcons.Trash, tr("Delete this brush version", "删除此笔刷版本")) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } },
    )
}

private fun Float.oneDecimal(): String = String.format(java.util.Locale.ROOT, "%.1f", this)

