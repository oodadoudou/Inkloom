package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import app.inkloom.document.Material
import app.inkloom.document.MaterialDisplay
import app.inkloom.document.MaterialFilter
import app.inkloom.document.MaterialSort
import androidx.compose.material3.HorizontalDivider
import app.inkloom.document.MaterialLibrary
import app.inkloom.document.MaterialShelf

/** Files a material import reads. */
internal enum class MaterialImportKind { IMAGES, BRUSH_TIPS, PACKAGE }

/** Everything the material library can ask of its host. [onDrop] is set where materials can be dragged onto the canvas. */
internal class MaterialLibraryActions(
    val item: MaterialItemActions,
    val folders: MaterialFolderActions,
    val onImport: (MaterialImportKind, folder: String) -> Unit,
    val onExportAll: (List<Material>, base: String) -> Unit,
    val onDrop: ((Material, Offset) -> Unit)? = null,
    val view: MaterialViewSettings = MaterialViewSettings(),
    val onView: (MaterialViewSettings) -> Unit = {},
)

private val TagShape = RoundedCornerShape(6.dp)

/**
 * CSP's material palette body: search, the folder tree, tag filters, the thumbnail grid and the
 * selected material. [bodyModifier] sizes the folder and grid area; with [fill] it takes the height left.
 */
@Composable
internal fun MaterialLibraryPane(shelf: MaterialShelf, tr: (String, String) -> String, actions: MaterialLibraryActions,
    modifier: Modifier = Modifier, bodyModifier: Modifier = Modifier, fill: Boolean = false) {
    var filter by remember { mutableStateOf(MaterialFilter()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var drag by remember { mutableStateOf<MaterialDrag?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val tree = MaterialLibrary.tree(shelf)
    // Window > Material [category]: the palette opens at that category's folder.
    MaterialPaletteFocus.requested?.let { androidx.compose.runtime.LaunchedEffect(it) { MaterialPaletteFocus.take()?.let { c -> filter = MaterialFilter(folder = c.path) } } }
    val folder = filter.folder?.takeIf { it in tree }
    val inFolder = shelf.materials.filter { folder == null || MaterialLibrary.inFolder(it, folder) }
    val tags = MaterialLibrary.tagsOf(inFolder)
    val shown = MaterialLibrary.filter(shelf.materials, filter.copy(folder = folder, tag = filter.tag?.takeIf { tag -> tags.any { it.equals(tag, true) } }),
        actions.view.sort, actions.view.descending)
    val selected = shelf.materials.firstOrNull { it.id == selectedId }
    val onDrag: ((MaterialDrag?, Boolean) -> Unit)? = actions.onDrop?.let { drop -> { next, dropped ->
        if (dropped && next != null) drop(next.material, next.position)
        drag = next.takeUnless { dropped }
    } }
    BoxWithConstraints(modifier.onGloballyPositioned { origin = it.positionInWindow() }) {
        val compact = maxWidth < 420.dp
        Column(if (fill) Modifier.fillMaxHeight() else Modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val body = if (fill) bodyModifier.weight(1f) else bodyModifier
            SearchRow(filter.query, tr, { filter = filter.copy(query = it) }, { actions.onImport(it, folder.orEmpty()) },
                onExport = { actions.onExportAll(shown, folder?.let(MaterialLibrary::parent).orEmpty()) }, canExport = shown.isNotEmpty(),
                view = actions.view, onView = actions.onView)
            val folders = @Composable { m: Modifier ->
                MaterialFolders(tree, folder, compact, tr, { filter = filter.copy(folder = it, tag = null, favorites = false) }, actions.folders, m,
                    favorites = filter.favorites, onFavorites = { filter = filter.copy(folder = null, tag = null, favorites = true) })
            }
            val grid = @Composable { m: Modifier ->
                Column(m, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (tags.isNotEmpty()) TagFilters(tags, filter.tag) { filter = filter.copy(tag = it) }
                    if (shown.isEmpty()) Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        StudioNote(if (shelf.materials.isEmpty()) tr("No materials yet", "还没有素材") else tr("Nothing found", "没有找到"))
                    } else MaterialGrid(shown, selectedId, { selectedId = it.id }, actions.item.onPlace, Modifier.fillMaxWidth(), onDrag,
                        display = actions.view.display, onFavorite = actions.item.onFavorite)
                }
            }
            if (compact) Column(body, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                folders(Modifier.fillMaxWidth()); grid(Modifier.weight(1f, fill = false))
            } else Row(body, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                folders(Modifier.width(150.dp).fillMaxHeight()); grid(Modifier.weight(1f))
            }
            selected?.let { MaterialDetails(it, tree, tr, actions.item) }
        }
        drag?.let { DragGhost(it, origin) }
    }
}

@Composable
private fun SearchRow(query: String, tr: (String, String) -> String, onQuery: (String) -> Unit, onImport: (MaterialImportKind) -> Unit,
    onExport: () -> Unit, canExport: Boolean, view: MaterialViewSettings, onView: (MaterialViewSettings) -> Unit) {
    var importing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(InkloomIcons.Search, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        StudioTextField(query, { onQuery(it.take(80)) }, tr("Search", "搜索"), Modifier.weight(1f).padding(start = 4.dp))
        Box {
            HoverTooltip(tr("Import", "导入")) {
                IconButton({ importing = true }, Modifier.size(32.dp)) { Icon(InkloomIcons.OpenFile, tr("Import", "导入"), Modifier.size(18.dp)) }
            }
            DropdownMenu(importing, { importing = false }) {
                listOf(MaterialImportKind.IMAGES to tr("Images", "图片"), MaterialImportKind.BRUSH_TIPS to tr("Brush tips", "笔尖"),
                    MaterialImportKind.PACKAGE to tr("Material package", "素材包")).forEach { (kind, label) ->
                    StudioMenuItem(text = { Text(label) }, onClick = { importing = false; onImport(kind) })
                }
            }
        }
        MaterialViewMenu(view, tr, onView)
        HoverTooltip(tr("Export shown", "导出所显示的")) {
            IconButton(onExport, Modifier.size(32.dp), enabled = canExport) {
                Icon(InkloomIcons.Archive, tr("Export shown", "导出所显示的"), Modifier.size(18.dp))
            }
        }
    }
}

/** CSP's Material palette menu > View and Sorting. */
@Composable
private fun MaterialViewMenu(view: MaterialViewSettings, tr: (String, String) -> String, onView: (MaterialViewSettings) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        HoverTooltip(tr("View", "显示")) {
            IconButton({ open = true }, Modifier.size(32.dp)) { Icon(InkloomIcons.Sort, tr("View", "显示"), Modifier.size(18.dp)) }
        }
        DropdownMenu(open, { open = false }) {
            fun check(on: Boolean): (@Composable () -> Unit)? = if (on) ({ Icon(InkloomIcons.Check, null) }) else null
            listOf(MaterialDisplay.DETAILS to tr("Details", "详细"), MaterialDisplay.LARGE to tr("Large thumbnails", "大缩略图"),
                MaterialDisplay.SMALL to tr("Small thumbnails", "小缩略图")).forEach { (display, label) ->
                StudioMenuItem(text = { Text(label) }, trailingIcon = check(view.display == display), onClick = { onView(view.copy(display = display)) })
            }
            HorizontalDivider()
            listOf(MaterialSort.NAME to tr("Name", "名称"), MaterialSort.DATE to tr("Date added", "添加日期"),
                MaterialSort.FREQUENCY to tr("Frequency", "使用频率"), MaterialSort.FOLDER to tr("Folder name", "文件夹名称")).forEach { (sort, label) ->
                StudioMenuItem(text = { Text(label) }, trailingIcon = check(view.sort == sort), onClick = { onView(view.copy(sort = sort)) })
            }
            HorizontalDivider()
            StudioMenuItem(text = { Text(tr("Sort ascending", "升序")) }, trailingIcon = check(!view.descending), onClick = { onView(view.copy(descending = false)) })
            StudioMenuItem(text = { Text(tr("Sort descending", "降序")) }, trailingIcon = check(view.descending), onClick = { onView(view.copy(descending = true)) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagFilters(tags: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        tags.forEach { tag ->
            val on = tag.equals(selected, ignoreCase = true)
            Text("#$tag", Modifier.clip(TagShape).border(1.dp, if (on) colors.onSurfaceVariant else colors.outline, TagShape)
                .background(if (on) colors.surfaceContainerHighest else Color.Transparent)
                .clickable { onSelect(if (on) null else tag) }.semantics { this.selected = on }
                .padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 11.sp, color = if (on) colors.onSurface else colors.onSurfaceVariant)
        }
    }
}

/** The dragged material's picture under the finger, above everything. */
@Composable
private fun DragGhost(drag: MaterialDrag, origin: Offset) {
    val half = with(LocalDensity.current) { 28.dp.roundToPx() }
    val at = drag.position - origin
    Popup(offset = IntOffset(at.x.toInt() - half, at.y.toInt() - half), properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = .85f), MaterialTileShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTileShape).padding(6.dp)) {
            MaterialThumbnail(drag.material)
        }
    }
}
