package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer

/** One brush category or group as the library lists it, in the column or as a tab. */
internal data class BrushCategoryEntry(
    val path: String,
    val label: String,
    val description: String,
    val count: Int,
    val depth: Int,
    val system: Boolean,
    val custom: Boolean,
    val hasChildren: Boolean,
    val collapsed: Boolean,
) {
    /** Brushes dropped here join it. */
    val dropTarget get() = system || custom
}

/** Where a lifted brush is, so a category under it can show it would take the brush. */
internal data class BrushDropHover(val dragging: Boolean, val category: String?)

/** The background of a category row or tab: the drop target under a lifted brush, else the selection. */
internal fun brushCategoryFill(entry: BrushCategoryEntry, selected: Boolean, hover: BrushDropHover): Color = when {
    hover.dragging && entry.dropTarget && hover.category == entry.path -> SageContainer
    hover.dragging && entry.dropTarget -> Paper
    selected -> SageContainer
    else -> Color.Transparent
}

/** Registers a category's window bounds as a drop target while it is composed. */
@Composable
internal fun Modifier.brushCategoryDropBounds(entry: BrushCategoryEntry, bounds: MutableMap<String, Rect>): Modifier {
    DisposableEffect(entry.path) { onDispose { bounds.remove(entry.path) } }
    return onGloballyPositioned { if (entry.dropTarget) bounds[entry.path] = it.boundsInWindow() }
}

/** Rename, duplicate and delete for a user's brush group. */
@Composable
internal fun BrushGroupMenu(expanded: Boolean, onDismiss: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit,
                            kind: app.inkloom.settings.BrushToolKind? = null, onKind: ((app.inkloom.settings.BrushToolKind) -> Unit)? = null) {
    // "Move to tool" swaps the menu for the drawing tools, the group's own one checked.
    var choosingKind by remember(expanded) { mutableStateOf(false) }
    val language = LocalUiLanguage.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = RoundedCornerShape(10.dp)) {
        if (choosingKind && onKind != null) {
            app.inkloom.settings.BrushToolKind.entries.forEach { option ->
                StudioMenuItem(text = { Text(brushKindLabel(option, language)) },
                    leadingIcon = { Icon(brushKindIcon(option), null, Modifier.size(18.dp)) },
                    trailingIcon = { if (option == kind) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                    onClick = { onDismiss(); if (option != kind) onKind(option) })
            }
            return@DropdownMenu
        }
        StudioMenuItem(text = { Text(tr("Rename group", "重命名分组")) }, onClick = { onDismiss(); onRename() })
        if (onKind != null) StudioMenuItem(text = { Text(tr("Move to tool", "移到工具")) }, onClick = { choosingKind = true })
        StudioMenuItem(text = { Text(tr("Duplicate group", "复制分组")) }, onClick = { onDismiss(); onDuplicate() })
        StudioMenuItem(text = { Text(tr("Delete group", "删除分组"), color = MaterialTheme.colorScheme.error) }, onClick = { onDismiss(); onDelete() })
    }
}

/**
 * The wide library's category column: Recent, All, the factory categories with the user's groups
 * nested under them, then the user's other groups. A long press drags a user group to reorder it
 * among its siblings ([onReorderGroup] with the group it was dropped on).
 */
@Composable
internal fun BrushCategoryColumn(
    entries: List<BrushCategoryEntry>,
    selected: String,
    state: LazyListState,
    width: Dp,
    hover: BrushDropHover,
    dropBounds: MutableMap<String, Rect>,
    onViewport: (Rect) -> Unit,
    onSelect: (String) -> Unit,
    onToggleCollapsed: (String) -> Unit,
    onReorderGroup: (String, String) -> Unit,
    groupMenu: @Composable (String) -> Unit,
    onGroupMenu: (String) -> Unit,
) {
    val description = tr("Brush categories", "笔刷分类")
    var draggingGroup by remember { mutableStateOf<String?>(null) }
    var groupDragPosition by remember { mutableStateOf<Offset?>(null) }
    LazyColumn(
        Modifier.width(width).fillMaxHeight().semantics { contentDescription = description }
            .onGloballyPositioned { onViewport(it.boundsInWindow()) }.background(Paper),
        state = state,
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        items(entries, key = { it.path }) { entry ->
            val currentReorder by rememberUpdatedState(onReorderGroup)
            val reorder = if (!entry.custom) Modifier else Modifier.pointerInput(entry.path, dropBounds) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { local -> draggingGroup = entry.path; groupDragPosition = dropBounds[entry.path]?.topLeft?.plus(local) },
                    onDrag = { change, _ -> change.consume(); groupDragPosition = dropBounds[entry.path]?.topLeft?.plus(change.position) },
                    onDragEnd = {
                        val target = groupDragPosition?.let { point ->
                            dropBounds.entries.firstOrNull { (path, bounds) -> path != entry.path && bounds.contains(point) }?.key
                        }
                        if (target != null) currentReorder(entry.path, target)
                        draggingGroup = null; groupDragPosition = null
                    },
                    onDragCancel = { draggingGroup = null; groupDragPosition = null },
                )
            }
            val isSelected = entry.path == selected
            val dropping = hover.dragging && entry.dropTarget && hover.category == entry.path
            Box {
                Row(
                    Modifier.fillMaxWidth().height(36.dp)
                        .semantics { contentDescription = entry.description; this.selected = isSelected }
                        .brushCategoryDropBounds(entry, dropBounds)
                        .background(if (draggingGroup == entry.path) SageContainer else brushCategoryFill(entry, isSelected, hover))
                        .then(if (dropping) Modifier.border(1.dp, Accent, RoundedCornerShape(8.dp)) else Modifier)
                        .clickable { onSelect(entry.path) }
                        .then(reorder)
                        .padding(start = (6 + entry.depth * 12).dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (entry.hasChildren) IconButton(onClick = { onToggleCollapsed(entry.path) }, modifier = Modifier.size(24.dp)) {
                        Icon(
                            if (entry.collapsed) InkloomIcons.ChevronRight else InkloomIcons.ChevronDown,
                            if (entry.collapsed) tr("Expand group ${entry.label}", "展开分组 ${entry.label}") else tr("Collapse group ${entry.label}", "收起分组 ${entry.label}"),
                            Modifier.size(16.dp), tint = MutedInk,
                        )
                    } else Spacer(Modifier.width(24.dp))
                    Text(entry.label, color = Ink, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(entry.count.toString(), color = MutedInk, fontSize = 9.sp)
                    if (entry.custom) IconButton(onClick = { onGroupMenu(entry.path) }, modifier = Modifier.size(26.dp)) {
                        Icon(InkloomIcons.MoreVertical, tr("Brush group actions ${entry.label}", "笔刷分组操作 ${entry.label}"), Modifier.size(17.dp), tint = MutedInk)
                    } else Spacer(Modifier.width(4.dp))
                }
                groupMenu(entry.path)
            }
        }
    }
}
