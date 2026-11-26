package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerSearch
import app.inkloom.document.LayerSearchKind
import app.inkloom.document.LayerSearchStatus
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper

private val FieldShape = RoundedCornerShape(8.dp)
private val MenuShape = RoundedCornerShape(10.dp)

/** The layer panel's search row: a boxed name field and the type / status / colour filters. */
@Composable
internal fun LayerSearchBar(search: LayerSearch, onSearch: (LayerSearch) -> Unit, modifier: Modifier = Modifier) {
    val fieldDescription = tr("Search layers", "搜索图层")
    Row(modifier.fillMaxWidth().height(38.dp).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(32.dp).clip(FieldShape).background(Field).border(1.dp, OutlineSoft, FieldShape).padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(InkloomIcons.Search, null, Modifier.size(16.dp), tint = MutedInk)
            Spacer(Modifier.width(6.dp))
            BasicTextField(search.query, { onSearch(search.copy(query = it)) }, Modifier.weight(1f).semantics { contentDescription = fieldDescription },
                singleLine = true, textStyle = TextStyle(color = Ink, fontSize = 12.sp), cursorBrush = SolidColor(Ink))
            if (search.query.isNotEmpty()) IconButton({ onSearch(search.copy(query = "")) }, Modifier.size(28.dp)) {
                Icon(InkloomIcons.Close, tr("Clear search", "清除搜索"), Modifier.size(15.dp), tint = MutedInk)
            }
        }
        Spacer(Modifier.width(4.dp))
        LayerSearchFilters(search, onSearch)
    }
}

@Composable
private fun LayerSearchFilters(search: LayerSearch, onSearch: (LayerSearch) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.size(32.dp).semantics { selected = search.hasFilters }) {
            Icon(if (search.hasFilters) InkloomIcons.Filter else InkloomIcons.FilterOff, tr("Layer filters", "图层筛选"),
                Modifier.size(18.dp), tint = if (search.hasFilters) Ink else MutedInk)
        }
        DropdownMenu(open, { open = false }, shape = MenuShape) {
            LayerSearchKind.entries.forEach { kind ->
                FilterItem(kindName(kind), kind in search.kinds) { onSearch(search.toggled(kind)) }
            }
            HorizontalDivider()
            LayerSearchStatus.entries.forEach { status ->
                FilterItem(statusName(status), status in search.statuses) { onSearch(search.toggled(status)) }
            }
            HorizontalDivider()
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LayerPaletteColor.entries.filter { it != LayerPaletteColor.NONE }.forEach { color ->
                    ColorFilterDot(color, color in search.colors) { onSearch(search.toggled(color)) }
                }
            }
            if (search.hasFilters) {
                HorizontalDivider()
                StudioMenuItem(text = { Text(tr("Clear filters", "清除筛选")) }, onClick = { onSearch(search.cleared()); open = false })
            }
        }
    }
}

@Composable
private fun FilterItem(label: String, checked: Boolean, onToggle: () -> Unit) {
    StudioMenuItem(text = { Text(label) }, onClick = onToggle, modifier = Modifier.semantics { selected = checked },
        trailingIcon = if (checked) ({ Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) }) else null)
}

@Composable
private fun ColorFilterDot(color: LayerPaletteColor, checked: Boolean, onToggle: () -> Unit) {
    val name = layerPaletteColorName(color)
    Box(Modifier.size(24.dp).clip(CircleShape).background(layerPaletteColor(color))
        .border(if (checked) 2.dp else 1.dp, if (checked) Ink else OutlineSoft, CircleShape)
        .clickable(onClick = onToggle).semantics { contentDescription = name; selected = checked },
        contentAlignment = Alignment.Center) {
        if (checked) Icon(InkloomIcons.Check, null, Modifier.size(14.dp), tint = Paper)
    }
}

@Composable
private fun kindName(kind: LayerSearchKind): String = when (kind) {
    LayerSearchKind.RASTER -> tr("Raster", "栅格")
    LayerSearchKind.VECTOR -> tr("Vector", "矢量")
    LayerSearchKind.FOLDER -> tr("Folder", "文件夹")
    LayerSearchKind.ADJUSTMENT -> tr("Adjustment", "调整")
    LayerSearchKind.GENERATED -> tr("Fill / tone", "填充／网点")
    LayerSearchKind.FIGURE -> tr("3D", "3D")
}

@Composable
private fun statusName(status: LayerSearchStatus): String = when (status) {
    LayerSearchStatus.VISIBLE -> tr("Visible", "显示")
    LayerSearchStatus.HIDDEN -> tr("Hidden", "隐藏")
    LayerSearchStatus.LOCKED -> tr("Locked", "锁定")
    LayerSearchStatus.CLIPPED -> tr("Clipped", "剪贴")
    LayerSearchStatus.DRAFT -> tr("Draft", "草稿")
    LayerSearchStatus.REFERENCE -> tr("Reference", "参照")
    LayerSearchStatus.MASK -> tr("Mask", "蒙版")
}
