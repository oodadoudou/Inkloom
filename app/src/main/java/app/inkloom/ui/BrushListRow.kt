package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.model.ImportedBrush
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer

/** A list row's height: a stroke and a name, as Clip Studio Paint's stroke view. */
internal val BrushRowHeight = 48.dp

/** Rows this wide give the stroke preview the extra room. */
private val WideBrushRow = 280.dp

/** How a brush row or card is marked: the current brush, picked for a batch, lifted or under a drop. */
internal data class BrushRowMarks(val selected: Boolean, val batchSelected: Boolean, val highlighted: Boolean, val pinned: Boolean)

/** "4.5 px" below 10 px, whole pixels above, as the context bar shows sizes. */
internal fun brushSizeLabel(size: Float): String =
    (if (size < 10f) "%.1f".format(java.util.Locale.ROOT, size) else size.toInt().toString()) + " px"

private fun fill(marks: BrushRowMarks): Color = if (marks.selected || marks.batchSelected || marks.highlighted) SageContainer else Paper

/** One brush in the list: its real stroke, its name and its size. */
@Composable
internal fun BrushListRow(brush: ImportedBrush, size: String?, marks: BrushRowMarks, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    BoxWithConstraints(modifier.fillMaxWidth().height(BrushRowHeight).padding(horizontal = 4.dp, vertical = 2.dp)) {
        val previewWidth = if (maxWidth >= WideBrushRow) (maxWidth * .42f).coerceAtMost(220.dp) else 96.dp
        Row(
            Modifier.fillMaxSize().clip(shape).background(fill(marks))
                .border(1.dp, if (marks.selected || marks.batchSelected) Accent else Color.Transparent, shape)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrushTipPreview(brush, Modifier.size(previewWidth, 28.dp))
            SubToolIconBadge(brush)
            Text(brush.name, Modifier.weight(1f), color = Ink, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (marks.pinned) Icon(InkloomIcons.Pin, tr("Pinned brush", "已置顶笔刷"), Modifier.size(14.dp), tint = MutedInk)
            if (marks.batchSelected) Icon(InkloomIcons.CheckCircle, null, Modifier.size(16.dp), tint = Ink)
            size?.let { Text(it, color = MutedInk, fontSize = 10.sp, maxLines = 1) }
        }
    }
}

/** One brush in the grid: its name over a larger stroke. */
@Composable
internal fun BrushGridCard(brush: ImportedBrush, marks: BrushRowMarks, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier.fillMaxWidth().height(104.dp).clip(shape).background(fill(marks))
            .border(1.dp, if (marks.selected || marks.batchSelected) Accent else OutlineSoft, shape).padding(7.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SubToolIconBadge(brush)
            Text(brush.name, Modifier.weight(1f), color = Ink, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (marks.pinned) Icon(InkloomIcons.Pin, tr("Pinned brush", "已置顶笔刷"), Modifier.size(14.dp), tint = MutedInk)
            if (marks.batchSelected) Icon(InkloomIcons.CheckCircle, null, Modifier.size(16.dp), tint = Ink)
        }
        Spacer(Modifier.height(4.dp))
        Surface(Modifier.fillMaxWidth().weight(1f), shape = RoundedCornerShape(6.dp), color = Paper) {
            BrushTipPreview(brush, Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 3.dp))
        }
    }
}

/**
 * A brush's long-press menu: the swipe actions (pin, find, delete) plus moving and exporting, so
 * they are found without knowing the swipe.
 */
@Composable
internal fun BrushRowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    pinned: Boolean,
    onPin: () -> Unit,
    onFind: (() -> Unit)?,
    onMove: (() -> Unit)?,
    onExport: () -> Unit,
    clearText: String?,
    onClear: (() -> Unit)?,
    onEdit: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    /** CSP's Register tool as material. */
    onRegister: (() -> Unit)? = null,
    /** Export sub tool as a CSP .sut file. */
    onExportSut: (() -> Unit)? = null,
    /** CSP's Sub tool settings: icon and colour. */
    onSubToolSettings: (() -> Unit)? = null,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, shape = RoundedCornerShape(10.dp)) {
        onEdit?.let { edit -> StudioMenuItem(text = { Text(tr("Edit", "编辑")) },
            leadingIcon = { Icon(InkloomIcons.Wrench, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); edit() }) }
        onSubToolSettings?.let { open -> StudioMenuItem(text = { Text(tr("Sub tool settings…", "辅助工具设置…")) },
            leadingIcon = { Icon(InkloomIcons.Brush, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); open() }) }
        onDuplicate?.let { copy -> StudioMenuItem(text = { Text(tr("Duplicate", "复制")) },
            leadingIcon = { Icon(InkloomIcons.Copy, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); copy() }) }
        StudioMenuItem(text = { Text(if (pinned) tr("Unpin", "取消置顶") else tr("Pin", "置顶")) },
            leadingIcon = { Icon(InkloomIcons.Pin, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); onPin() })
        onFind?.let { find -> StudioMenuItem(text = { Text(tr("Find", "查找原组")) },
            leadingIcon = { Icon(InkloomIcons.Search, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); find() }) }
        HorizontalDivider(color = OutlineSoft)
        onMove?.let { move -> StudioMenuItem(text = { Text(tr("Move to group", "移到分组")) },
            leadingIcon = { Icon(InkloomIcons.Folder, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); move() }) }
        StudioMenuItem(text = { Text(tr("Export", "导出")) },
            leadingIcon = { Icon(InkloomIcons.Upload, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); onExport() })
        onExportSut?.let { export -> StudioMenuItem(text = { Text(tr("Export sub tool (.sut)", "导出辅助工具 (.sut)")) },
            leadingIcon = { Icon(InkloomIcons.Upload, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); export() }) }
        onRegister?.let { register -> StudioMenuItem(text = { Text(tr("Register tool as material", "将工具登记为素材")) },
            leadingIcon = { Icon(InkloomIcons.Image, null, Modifier.size(18.dp)) }, onClick = { onDismiss(); register() }) }
        if (onClear != null && clearText != null) {
            HorizontalDivider(color = OutlineSoft)
            StudioMenuItem(text = { Text(clearText, color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(InkloomIcons.Trash, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) },
                onClick = { onDismiss(); onClear() })
        }
    }
}

/** The sub tool waiting for its .sut file to be picked. */
internal object BrushSutExport {
    private val state = androidx.compose.runtime.mutableStateOf<app.inkloom.model.ImportedBrush?>(null)
    var pending: app.inkloom.model.ImportedBrush?
        get() = state.value
        set(value) { state.value = value }
}
