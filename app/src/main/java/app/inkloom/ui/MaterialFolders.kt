package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.MaterialLibrary

/** Folder commands from the folder list. */
internal class MaterialFolderActions(
    val onAdd: (parent: String, name: String) -> Unit,
    val onMove: (from: String, to: String) -> Unit,
    val onDelete: (String) -> Unit,
)

/** What the folder list is editing in place: a new folder's name, or a folder's path. */
private sealed interface FolderDraft {
    data class New(val parent: String) : FolderDraft
    data class Rename(val path: String) : FolderDraft
}

/**
 * The material folder tree: everything, then each folder indented under its parent. [compact]
 * lays the folders out as one scrolling row for narrow windows.
 */
@Composable
internal fun MaterialFolders(tree: List<String>, selected: String?, compact: Boolean, tr: (String, String) -> String,
    onSelect: (String?) -> Unit, actions: MaterialFolderActions, modifier: Modifier = Modifier,
    favorites: Boolean = false, onFavorites: () -> Unit = {}) {
    var draft by remember { mutableStateOf<FolderDraft?>(null) }
    val rows: @Composable () -> Unit = {
        FolderRow(tr("All", "全部"), 0, selected == null && !favorites, compact) { onSelect(null) }
        // CSP's Favorite folder: the materials marked with the heart.
        FolderRow(tr("Favorite", "收藏"), 0, favorites, compact, InkloomIcons.Heart, onFavorites)
        tree.forEach { path ->
            FolderRow(if (compact) materialFolderLabel(path, tr) else materialFolderName(path, tr), if (compact) 0 else MaterialLibrary.depth(path) - 1, path == selected && !favorites, compact) { onSelect(path) }
        }
    }
    val tools: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FolderIcon(InkloomIcons.FolderAdd, tr("New folder", "新建文件夹")) { draft = FolderDraft.New(selected.orEmpty()) }
            selected?.let { path -> FolderMenu(tr, onRename = { draft = FolderDraft.Rename(path) }, onDelete = { actions.onDelete(path); onSelect(MaterialLibrary.parent(path).ifEmpty { null }) }) }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (compact) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) { rows() }
            tools()
        } else {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) { rows() }
            tools()
        }
        draft?.let { current ->
            FolderNameField(current, tr, onDone = { text ->
                when (current) {
                    is FolderDraft.New -> runCatching { actions.onAdd(current.parent, text) }
                    is FolderDraft.Rename -> runCatching { actions.onMove(current.path, text); onSelect(MaterialLibrary.folderPath(text)) }
                }
                draft = null
            }, onCancel = { draft = null })
        }
    }
}

@Composable
private fun FolderRow(label: String, indent: Int, selected: Boolean, compact: Boolean, icon: ImageVector = InkloomIcons.Folder, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTileShape
    val base = if (compact) Modifier.border(1.dp, if (selected) colors.onSurfaceVariant else colors.outline, shape) else Modifier.fillMaxWidth()
    Row(base.clip(shape).background(if (selected) colors.surfaceContainerHighest else Color.Transparent).clickable(onClick = onClick)
        .semantics { this.selected = selected }.height(30.dp).padding(start = 8.dp + 12.dp * indent, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FolderIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick, Modifier.size(32.dp)) { Icon(icon, label, Modifier.size(18.dp)) }
    }
}

@Composable
private fun FolderMenu(tr: (String, String) -> String, onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FolderIcon(InkloomIcons.MoreVertical, tr("Folder", "文件夹")) { open = true }
        DropdownMenu(open, { open = false }) {
            StudioMenuItem(text = { Text(tr("Rename", "重命名")) }, onClick = { open = false; onRename() })
            StudioMenuItem(text = { Text(tr("Delete folder", "删除文件夹")) }, leadingIcon = { Icon(InkloomIcons.Trash, null) },
                onClick = { open = false; onDelete() })
        }
    }
}

/** A boxed field for a folder's name (a new folder) or its whole path (renaming moves it). */
@Composable
private fun FolderNameField(draft: FolderDraft, tr: (String, String) -> String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(draft) { mutableStateOf(if (draft is FolderDraft.Rename) draft.path else "") }
    val label = if (draft is FolderDraft.New) tr("Folder name", "文件夹名称") else tr("Folder", "文件夹")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        StudioTextField(text, { text = it.take(200) }, label, Modifier.weight(1f))
        FolderIcon(InkloomIcons.Check, tr("OK", "确定")) { if (text.isNotBlank()) onDone(text) else onCancel() }
        FolderIcon(InkloomIcons.Close, tr("Cancel", "取消"), onCancel)
    }
}
