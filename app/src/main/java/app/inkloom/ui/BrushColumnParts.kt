package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.CspAntiAlias
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer

/** A stroke row in the brush column: tall enough for the stroke to read, as CSP's Sub Tool palette. */
internal val BrushStrokeRowHeight = 52.dp

/** Test tag of the brush column's command row (import, duplicate, delete). */
internal const val BrushColumnCommandsTag = "brush-column-commands"

/** Test tag of the anti-aliasing row in Tool property. */
internal const val AntiAliasRowTag = "brush-anti-alias"

/**
 * One brush in a drawing tool's column, as Clip Studio Paint shows it: the stroke across the whole
 * row, the name right-aligned under it, the current brush filled.
 */
@Composable
internal fun BrushStrokeRow(brush: ImportedBrush, marks: BrushRowMarks, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    val filled = marks.selected || marks.batchSelected || marks.highlighted
    Box(modifier.fillMaxWidth().height(BrushStrokeRowHeight).padding(horizontal = 4.dp, vertical = 1.dp)) {
        Box(Modifier.fillMaxSize().clip(shape).background(if (filled) SageContainer else Paper)) {
            BrushTipPreview(brush, Modifier.fillMaxWidth().height(30.dp).padding(start = 10.dp, end = 10.dp, top = 4.dp))
            Row(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                if (marks.pinned) Icon(InkloomIcons.Pin, tr("Pinned brush", "已置顶笔刷"), Modifier.size(12.dp), tint = MutedInk)
                if (marks.batchSelected) Icon(InkloomIcons.CheckCircle, null, Modifier.size(14.dp), tint = Ink)
                Text(brush.name, Modifier.padding(start = 4.dp), color = Ink, fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
            }
        }
    }
}

/** A group tab's icon: the drawing tool the group belongs to. */
internal fun brushGroupIcon(path: String, assignments: Map<String, BrushToolKind>): ImageVector? =
    BrushToolKinds.ofGroup(path, assignments)?.let(::brushKindIcon)

/** The column's foot, as CSP's Sub Tool palette: import, duplicate the current brush, delete it. */
@Composable
internal fun BrushColumnCommands(onImport: () -> Unit, onDuplicate: (() -> Unit)?, onDelete: (() -> Unit)?) {
    HorizontalDivider(color = OutlineSoft)
    Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 4.dp).testTag(BrushColumnCommandsTag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
        ColumnCommand(InkloomIcons.Download, tr("Import brushes", "导入笔刷"), onImport)
        ColumnCommand(InkloomIcons.Copy, tr("Duplicate brush", "复制笔刷"), onDuplicate)
        ColumnCommand(InkloomIcons.Trash, tr("Delete brush", "删除笔刷"), onDelete)
    }
}

@Composable
private fun ColumnCommand(icon: ImageVector, label: String, onClick: (() -> Unit)?) {
    IconButton(onClick = { onClick?.invoke() }, enabled = onClick != null, modifier = Modifier.size(32.dp)) {
        Icon(icon, label, Modifier.size(18.dp), tint = if (onClick != null) Ink else OutlineSoft)
    }
}

/** Anti-aliasing as Clip Studio Paint's four buttons: none, weak, medium, strong. */
@Composable
internal fun AntiAliasRow(mode: Int, onMode: (Int) -> Unit, modifier: Modifier = Modifier) {
    val label = tr("Anti-aliasing", "抗锯齿")
    val names = listOf(tr("None", "无"), tr("Weak", "弱"), tr("Medium", "中"), tr("Strong", "强"))
    val icons = listOf(InkloomIcons.AntiAliasNone, InkloomIcons.AntiAliasWeak, InkloomIcons.AntiAliasMedium, InkloomIcons.AntiAliasStrong)
    val current = CspAntiAlias.normalize(mode)
    Row(modifier.fillMaxWidth().height(32.dp).testTag(AntiAliasRowTag), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = MutedInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        val shape = RoundedCornerShape(8.dp)
        Row(Modifier.clip(shape).border(1.dp, OutlineSoft, shape)) {
            icons.forEachIndexed { index, icon ->
                val on = index == current
                val description = "$label ${names[index]}"
                Box(Modifier.size(34.dp, 30.dp).background(if (on) SageContainer else Color.Transparent)
                    .clickable(role = Role.RadioButton) { if (!on) onMode(index) }
                    .semantics { contentDescription = description; selected = on },
                    contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(18.dp), tint = if (on) Ink else MutedInk)
                }
            }
        }
    }
}

/** CSP's texture mode names. */
internal fun textureModeLabel(mode: Int, language: app.inkloom.settings.UiLanguage): String {
    val zh = language == app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE
    return when (mode) {
        app.inkloom.document.CspTextureComposite.NORMAL -> if (zh) "标准" else "Normal"
        app.inkloom.document.CspTextureComposite.MULTIPLY -> if (zh) "正片叠底" else "Multiply"
        app.inkloom.document.CspTextureComposite.SUBTRACT -> if (zh) "减去" else "Subtract"
        app.inkloom.document.CspTextureComposite.DARKEN -> if (zh) "变暗" else "Darken"
        app.inkloom.document.CspTextureComposite.OUTLINE -> if (zh) "轮廓" else "Outline"
        app.inkloom.document.CspTextureComposite.OVERLAY -> if (zh) "叠加" else "Overlay"
        app.inkloom.document.CspTextureComposite.COLOR_DODGE -> if (zh) "颜色减淡" else "Color dodge"
        app.inkloom.document.CspTextureComposite.COLOR_BURN -> if (zh) "颜色加深" else "Color burn"
        app.inkloom.document.CspTextureComposite.HARD_MIX -> if (zh) "实色混合" else "Hard mix"
        else -> if (zh) "高度" else "Height"
    }
}
