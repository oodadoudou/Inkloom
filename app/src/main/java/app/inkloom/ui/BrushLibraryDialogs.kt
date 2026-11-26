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

// The brush library's dialogs: moving brushes between groups, managing groups, import issues and versions.

@Composable
internal fun BrushMoveToGroupDialog(brush: ImportedBrush, groups: List<String>, onDismiss: () -> Unit, onMove: (String) -> Unit) {
    var groupName by remember(brush.id) { mutableStateOf(brush.groupName) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Move brush", "移动笔刷")) },
        text = {
            Column(Modifier.dialogContentWidth(320.dp, 440.dp)) {
                Text(brush.name, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                StudioOutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(BrushGroupOperations.MAX_PATH_LENGTH) },
                    label = { Text(tr("Group", "分组")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (groups.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(top = 8.dp)) {
                    groups.forEach { group -> item(group) { StudioFilterChip(selected = groupName.equals(group, true), onClick = { groupName = group }, label = { Text(group, maxLines = 1) }) } }
                }
                TextButton(onClick = { onMove("") }) { Text(tr("Move to Ungrouped", "移到未分组")) }
            }
        },
        confirmButton = { Button(onClick = { onMove(groupName) }, enabled = BrushGroupOperations.normalize(groupName).isNotBlank()) { Text(tr("Move", "移动")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}

@Composable
internal fun BrushBatchGroupDialog(
    count: Int,
    groups: List<String>,
    operation: BrushBatchGroupOperation,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
) {
    var groupName by remember(operation) { mutableStateOf("") }
    val moving = operation == BrushBatchGroupOperation.MOVE
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (moving) tr("Move selected brushes", "移动所选笔刷") else tr("Copy selected brushes", "复制所选笔刷")) },
        text = {
            Column(Modifier.dialogContentWidth(320.dp, 440.dp)) {
                Text("$count ${tr("brushes selected", "支笔刷已选择")}", color = MutedInk, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                StudioOutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it.take(BrushGroupOperations.MAX_PATH_LENGTH) },
                    label = { Text(tr("Destination group", "目标分组")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (groups.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(top = 8.dp)) {
                    groups.forEach { group -> item(group) { StudioFilterChip(selected = groupName.equals(group, true), onClick = { groupName = group }, label = { Text(group, maxLines = 1) }) } }
                }
                TextButton(onClick = { onApply("") }) { Text(if (moving) tr("Move to Ungrouped", "移到未分组") else tr("Copy to Ungrouped", "复制到未分组")) }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(groupName) }, enabled = BrushGroupOperations.normalize(groupName).isNotBlank()) {
                Text(if (moving) tr("Move selected", "移动所选") else tr("Copy selected", "复制所选"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}

@Composable
internal fun BrushGroupManagerDialog(groups: List<String>, onDismiss: () -> Unit, onRename: (String, String) -> Unit, onMove: (String, Int) -> Unit, onCreate: (String) -> Unit, initialParent: String? = null) {
    var selected by remember { mutableStateOf(groups.firstOrNull().orEmpty()) }
    LaunchedEffect(groups) { if (groups.none { it == selected }) selected = groups.firstOrNull().orEmpty() }
    var replacement by remember(selected) { mutableStateOf(selected) }
    var newGroupPath by remember(initialParent) { mutableStateOf("") }
    val normalizedParent = BrushGroupOperations.normalize(initialParent.orEmpty())
    val normalizedInputGroup = BrushGroupOperations.normalize(newGroupPath)
    val normalizedNewGroup = if (normalizedParent.isNotBlank() && '/' !in newGroupPath) {
        BrushGroupOperations.normalize("$normalizedParent/$normalizedInputGroup")
    } else normalizedInputGroup
    StudioDialog(
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        onDismissRequest = onDismiss,
        title = { Text(tr("Manage groups", "管理分组")) },
        text = {
            Column(Modifier.dialogContentWidth(320.dp, 440.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StudioOutlinedTextField(
                        value = newGroupPath,
                        onValueChange = { newGroupPath = it.take(BrushGroupOperations.MAX_PATH_LENGTH) },
                        label = { Text(tr("New group path", "新建分组路径")) },
                        supportingText = {
                            Text(
                                if (normalizedParent.isBlank()) tr("Use / for nested groups", "用 / 嵌套分组")
                                else tr("Inside ${BrushGroupOperations.displayName(normalizedParent)}", "位于 ${BrushGroupOperations.displayName(normalizedParent)}"),
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f).semantics { contentDescription = "New brush group path" },
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onCreate(normalizedNewGroup); selected = normalizedNewGroup; newGroupPath = "" },
                        enabled = normalizedInputGroup.isNotBlank() && !newGroupPath.trimEnd().endsWith('/') && groups.none { it.equals(normalizedNewGroup, true) },
                    ) { Text(tr("Create", "创建")) }
                }
                Spacer(Modifier.height(8.dp))
                if (groups.isEmpty()) {
                    Text(tr("No groups yet", "还没有分组"), color = MutedInk)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                        groups.forEach { group -> item(group) { StudioFilterChip(selected = selected == group, onClick = { selected = group }, label = { Text(group, maxLines = 1) }) } }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        val selectedIndex = groups.indexOf(selected)
                        OutlinedButton(onClick = { onMove(selected, -1) }, enabled = selectedIndex > 0) { Icon(InkloomIcons.Back, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(tr("Earlier", "前移")) }
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(onClick = { onMove(selected, 1) }, enabled = selectedIndex in 0 until groups.lastIndex) { Text(tr("Later", "后移")); Spacer(Modifier.width(5.dp)); Icon(InkloomIcons.ChevronRight, null, Modifier.size(16.dp)) }
                    }
                    StudioOutlinedTextField(
                        value = replacement,
                        onValueChange = { replacement = it.take(BrushGroupOperations.MAX_PATH_LENGTH) },
                        label = { Text(tr("Rename selected group", "重命名所选分组")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (replacement.trim() != selected && replacement.trim() in groups) Text(tr("Merges with the existing group.", "将与已有分组合并。"), color = MutedInk, fontSize = 11.sp)
                    TextButton(onClick = { onRename(selected, "") }) { Text(tr("Remove group and keep brushes", "移除分组并保留笔刷")) }
                }
            }
        },
        confirmButton = { Button(onClick = { onRename(selected, replacement) }, enabled = selected.isNotBlank() && BrushGroupOperations.normalize(replacement).isNotBlank()) { Text(tr("Rename", "重命名")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } },
    )
}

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


@Composable
internal fun BrushGroupRenameDialog(value: String, onValue: (String) -> Unit, onDismiss: () -> Unit, onRename: () -> Unit) {
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Rename brush group", "重命名笔刷分组")) },
        text = { StudioOutlinedTextField(value, { onValue(it.take(BrushGroupOperations.MAX_PATH_LENGTH)) }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { Button(onClick = onRename, enabled = BrushGroupOperations.normalize(value).isNotBlank()) { Text(tr("Rename", "重命名")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}

@Composable
internal fun BrushGroupDeleteDialog(count: Int, onDismiss: () -> Unit, onDelete: () -> Unit) {
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Delete brush group?", "删除笔刷分组？")) },
        text = { Text(tr("Its $count brushes are removed too.", "其中的 $count 支笔刷也会移除。")) },
        confirmButton = { Button(onClick = onDelete) { Text(tr("Delete", "删除")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}
