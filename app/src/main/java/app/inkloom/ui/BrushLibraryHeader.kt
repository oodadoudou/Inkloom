package app.inkloom.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Paper
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft

/** What the library's "…" menu offers, grouped: view, the current brush, managing, adding. */
internal data class BrushLibraryMenu(
    val gridLayout: Boolean,
    val onGridLayout: (Boolean) -> Unit,
    val historyEnabled: Boolean,
    val onHistory: () -> Unit,
    val managing: Boolean,
    val onManaging: (Boolean) -> Unit,
    val onManageGroups: () -> Unit,
    val onNewBrush: () -> Unit,
    val onImportFiles: () -> Unit,
    val onImportFolder: () -> Unit,
    val importIssues: Int,
    val onImportIssues: () -> Unit,
)

/** The library's one header row: search, and everything else under "…". The brush's settings live in Tool Settings. */
@Composable
internal fun BrushLibraryHeader(
    searchOpen: Boolean,
    onSearch: () -> Unit,
    menu: BrushLibraryMenu,
    action: (@Composable () -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    fun item(action: () -> Unit): () -> Unit = { open = false; action() }
    Row(Modifier.fillMaxWidth().height(36.dp).padding(start = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onSearch, modifier = Modifier.size(32.dp)) {
            Icon(if (searchOpen) InkloomIcons.Close else InkloomIcons.Search,
                if (searchOpen) tr("Close brush search", "关闭笔刷搜索") else tr("Search brushes", "搜索笔刷"), tint = Ink)
        }
        Spacer(Modifier.weight(1f))
        action?.invoke()
        Box {
            IconButton(onClick = { open = true }, modifier = Modifier.size(32.dp)) {
                Icon(InkloomIcons.More, tr("Brush library menu", "笔刷库菜单"), tint = Ink)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(10.dp)) {
                StudioMenuItem(text = { Text(if (menu.gridLayout) tr("List view", "列表视图") else tr("Grid view", "网格视图")) },
                    leadingIcon = { Icon(if (menu.gridLayout) InkloomIcons.Subtools else InkloomIcons.Grid, null, Modifier.size(18.dp)) },
                    onClick = item { menu.onGridLayout(!menu.gridLayout) })
                HorizontalDivider(color = OutlineSoft)
                StudioMenuItem(text = { Text(tr("Version history", "版本历史")) }, enabled = menu.historyEnabled,
                    leadingIcon = { Icon(InkloomIcons.History, null, Modifier.size(18.dp)) }, onClick = item(menu.onHistory))
                HorizontalDivider(color = OutlineSoft)
                StudioMenuItem(text = { Text(if (menu.managing) tr("Done selecting", "结束选择") else tr("Select multiple", "批量选择")) },
                    leadingIcon = { Icon(InkloomIcons.Checklist, null, Modifier.size(18.dp)) }, onClick = item { menu.onManaging(!menu.managing) })
                StudioMenuItem(text = { Text(tr("Manage groups", "管理分组")) },
                    leadingIcon = { Icon(InkloomIcons.FolderAdd, null, Modifier.size(18.dp)) }, onClick = item(menu.onManageGroups))
                HorizontalDivider(color = OutlineSoft)
                StudioMenuItem(text = { Text(tr("New brush", "新建笔刷")) },
                    leadingIcon = { Icon(InkloomIcons.Brush, null, Modifier.size(18.dp)) }, onClick = item(menu.onNewBrush))
                StudioMenuItem(text = { Text(tr("Import from files", "从文件导入")) },
                    leadingIcon = { Icon(InkloomIcons.Download, null, Modifier.size(18.dp)) }, onClick = item(menu.onImportFiles))
                StudioMenuItem(text = { Text(tr("Import folder", "导入文件夹")) },
                    leadingIcon = { Icon(InkloomIcons.Folder, null, Modifier.size(18.dp)) }, onClick = item(menu.onImportFolder))
                if (menu.importIssues > 0) StudioMenuItem(
                    text = { Text(tr("Import issues (${menu.importIssues})", "导入问题（${menu.importIssues}）")) },
                    leadingIcon = { Icon(InkloomIcons.Alert, null, Modifier.size(18.dp)) }, onClick = item(menu.onImportIssues))
            }
        }
    }
}

/** Picking several brushes: the count, all, move, copy and delete. */
@Composable
internal fun BrushManagementBar(
    selected: Int,
    description: String,
    canDelete: Boolean,
    onExit: () -> Unit,
    onAll: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(40.dp).background(Paper).padding(horizontal = 6.dp).semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onExit, modifier = Modifier.size(32.dp)) { Icon(InkloomIcons.Close, tr("Exit brush management", "退出笔刷管理")) }
        Text("$selected ${tr("selected", "已选择")}", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = onAll) { Text(tr("All", "全选"), fontSize = 11.sp) }
        TextButton(onClick = onMove, enabled = selected > 0) { Text(tr("Move", "移动"), fontSize = 11.sp) }
        TextButton(onClick = onCopy, enabled = selected > 0) { Text(tr("Copy", "复制"), fontSize = 11.sp) }
        IconButton(onClick = onDelete, enabled = canDelete, modifier = Modifier.size(32.dp)) {
            Icon(InkloomIcons.Trash, tr("Delete selected brushes", "删除所选笔刷"), tint = MaterialTheme.colorScheme.error)
        }
    }
    HorizontalDivider(color = OutlineSoft)
}
