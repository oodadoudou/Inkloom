package app.inkloom.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/** Below this width the library shows its groups as tabs above the list, so the list keeps the full width. */
internal val BrushGroupTabsBelow = 300.dp

/**
 * Groups as a strip of tabs over the brush list, Recent first, as Clip Studio Paint's Tool Group
 * palette shows them. A brush dragged onto a tab joins that group; a long press on a user group's
 * tab offers its actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BrushGroupTabs(
    entries: List<BrushCategoryEntry>,
    selected: String,
    state: LazyListState,
    hover: BrushDropHover,
    dropBounds: MutableMap<String, Rect>,
    onViewport: (Rect) -> Unit,
    onSelect: (String) -> Unit,
    groupMenu: @Composable (String) -> Unit,
    onGroupMenu: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** A tab's icon before its name, as CSP's group tabs; none when null. */
    icon: (String) -> androidx.compose.ui.graphics.vector.ImageVector? = { null },
) {
    val description = tr("Brush group tabs", "笔刷分组标签")
    val actionsLabel = tr("Group actions", "分组操作")
    LazyRow(
        modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = description }
            .onGloballyPositioned { onViewport(it.boundsInWindow()) },
        state = state,
        contentPadding = PaddingValues(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(entries, key = { it.path }) { entry ->
            val isSelected = entry.path == selected
            val dropping = hover.dragging && entry.dropTarget && hover.category == entry.path
            val shape = RoundedCornerShape(8.dp)
            Box {
                Box(
                    Modifier.height(28.dp).clip(shape)
                        .brushCategoryDropBounds(entry, dropBounds)
                        .background(brushCategoryFill(entry, isSelected, hover))
                        .border(1.dp, if (dropping) Accent else if (isSelected) Ink.copy(alpha = .2f) else OutlineSoft, shape)
                        .combinedClickable(onLongClickLabel = if (entry.custom) actionsLabel else null,
                            onLongClick = if (entry.custom) ({ onGroupMenu(entry.path) }) else null) { onSelect(entry.path) }
                        .semantics { contentDescription = entry.description; this.selected = isSelected }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    icon(entry.path)?.let { androidx.compose.material3.Icon(it, null, Modifier.padding(end = 4.dp).size(14.dp), tint = if (isSelected) Ink else MutedInk) }
                    Text(entry.label, color = if (isSelected) Ink else MutedInk, fontSize = 11.sp, maxLines = 1,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                groupMenu(entry.path)
            }
        }
    }
}
