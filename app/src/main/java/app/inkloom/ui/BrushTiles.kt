package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.BrushPages
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer
import java.util.UUID

/** What the brush tiles show and change: the library, the user's pages of tiles, and the brush in use. */
internal class BrushTilesHost(
    /** Every brush the tiles may show: the factory catalog and the user's own records. */
    val library: List<ImportedBrush>,
    /** The user's own records, as stored; new and copied brushes are added to these. */
    val stored: List<ImportedBrush>,
    val pages: BrushPages,
    val onPages: (BrushPages) -> Unit,
    val selectedBrushId: String?,
    val groupKinds: Map<String, BrushToolKind>,
    val onSelect: (ImportedBrush) -> Unit,
    /** All of a brush's settings, in its own window. */
    val onOpenSettings: (ImportedBrush) -> Unit,
    val onReplaceStored: (List<ImportedBrush>) -> Unit,
    val onDeleteBrush: (String) -> Unit,
    val onExport: (ImportedBrush) -> Unit,
    /** Opens the file picker for brush files; what it imports lands on the page shown. */
    val onImport: () -> Unit,
)

/**
 * Brush tiles: a row of pages the user names and arranges, and on each page its brushes as small
 * tiles, four across. A tap picks a brush and a tap on the picked one opens its settings; holding a
 * tile drags it to another place or onto another page's tab, and releasing it unmoved opens its
 * menu. The last tile adds a brush: a new one, from files, or from the library.
 */
@Composable
internal fun BrushTilesPane(host: BrushTilesHost, modifier: Modifier = Modifier) {
    val pages = host.pages
    val current = pages.currentIndex
    val library = remember(host.library) { host.library.associateBy { it.id } }
    val tiles = remember(pages, library) { pages.brushes(current, library) }
    val latestPages by rememberUpdatedState(pages)
    val latestTiles by rememberUpdatedState(tiles)
    val tileBounds = remember { mutableMapOf<String, Rect>() }
    val tabBounds = remember { mutableMapOf<Int, Rect>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var menuBrush by remember { mutableStateOf<String?>(null) }
    var pageMenu by remember { mutableStateOf<Int?>(null) }
    var renamePage by remember { mutableStateOf<Int?>(null) }
    var renameBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    var deleteBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    var pickFromLibrary by remember { mutableStateOf(false) }
    // Brushes imported from the "+" tile land on the page that was shown, after its other tiles.
    var importInto by remember { mutableStateOf<Pair<Int, Set<String>>?>(null) }
    LaunchedEffect(host.stored) {
        val (page, known) = importInto ?: return@LaunchedEffect
        val added = host.stored.map { it.id }.filterNot { it in known }
        if (added.isEmpty()) return@LaunchedEffect
        host.onPages(latestPages.addBrushes(page, added))
        importInto = page to (known + added)
    }
    val newPageName = tr("New page", "新页面")
    val newBrushName = tr("New brush", "新笔刷")
    val createdHere = tr("Created in Inkloom", "在 Inkloom 中创建")
    val copySuffix = tr("copy", "副本")

    fun drop(brush: ImportedBrush) {
        val start = tileBounds[brush.id]?.center ?: return
        val point = start + dragOffset
        val onTab = tabBounds.entries.firstOrNull { (index, bounds) -> index != current && bounds.contains(point) }?.key
        val target = latestTiles.indexOfFirst { tile -> tileBounds[tile.id]?.contains(point) == true }
        val from = latestTiles.indexOfFirst { it.id == brush.id }
        when {
            onTab != null -> host.onPages(latestPages.moveBrushToPage(brush.id, current, onTab))
            target >= 0 && from >= 0 && target != from -> host.onPages(latestPages.moveBrush(current, from, target))
            dragOffset.getDistance() < 12f -> menuBrush = brush.id
        }
    }
    fun duplicate(brush: ImportedBrush) {
        val copyId = UUID.randomUUID().toString()
        val updated = BrushGroupDrop.into(host.stored, host.library.filter { it.format == BrushFormat.SYSTEM },
            setOf(brush.id), brush.groupName, copy = true, copySuffix) { copyId }
        host.onReplaceStored(updated)
        val at = latestTiles.indexOfFirst { it.id == brush.id }.let { if (it < 0) null else it + 1 }
        host.onPages(latestPages.addBrush(current, copyId, at))
        updated.firstOrNull { it.id == copyId }?.let(host.onSelect)
    }
    fun newBrush() {
        val created = BrushPresetV5Import.createUserRecord(ImportedBrush(name = newBrushName, format = BrushFormat.INKLOOM,
            compatibility = Compatibility.COMPLETE, sizeBytes = 0L, report = listOf(createdHere)))
        host.onReplaceStored(host.stored + created)
        host.onPages(latestPages.addBrush(current, created.id))
        host.onSelect(created)
        host.onOpenSettings(created)
    }

    Column(modifier.background(Paper)) {
        // The pages: a tap shows one, holding one offers rename, copy, move and delete.
        Row(Modifier.fillMaxWidth().height(30.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            pages.pages.forEachIndexed { index, page ->
                Box {
                    val shown = index == current
                    Text(page.name, Modifier.height(PanelMetrics.BrushPageTagHeight).clip(RoundedCornerShape(4.dp))
                        .background(if (shown) SageContainer else Color.Transparent)
                        .border(1.dp, if (shown) Accent else Color.Transparent, RoundedCornerShape(4.dp))
                        .onGloballyPositioned { tabBounds[index] = it.boundsInWindow() }
                        .semantics { contentDescription = page.name; selected = shown }
                        .clickable { host.onPages(latestPages.select(index)) }
                        .pointerInput(index) {
                            detectDragGesturesAfterLongPress(onDragStart = { pageMenu = index }, onDrag = { change, _ -> change.consume() },
                                onDragEnd = {})
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                        color = if (shown) Ink else MutedInk, fontSize = 12.sp, maxLines = 1)
                    DropdownMenu(pageMenu == index, { pageMenu = null }) {
                        StudioMenuItem(text = { Text(tr("Rename", "重命名")) }, onClick = { pageMenu = null; renamePage = index })
                        StudioMenuItem(text = { Text(tr("Duplicate", "复制")) }, onClick = {
                            pageMenu = null; host.onPages(latestPages.duplicatePage(index, "${page.name} $copySuffix"))
                        })
                        StudioMenuItem(text = { Text(tr("Move left", "左移")) }, enabled = index > 0,
                            onClick = { pageMenu = null; host.onPages(latestPages.movePage(index, index - 1)) })
                        StudioMenuItem(text = { Text(tr("Move right", "右移")) }, enabled = index < pages.pages.lastIndex,
                            onClick = { pageMenu = null; host.onPages(latestPages.movePage(index, index + 1)) })
                        HorizontalDivider(color = OutlineSoft)
                        StudioMenuItem(text = { Text(tr("Delete page", "删除页面")) }, enabled = pages.pages.size > 1,
                            onClick = { pageMenu = null; host.onPages(latestPages.deletePage(index)) })
                    }
                }
            }
            Box(Modifier.size(PanelMetrics.BrushPageTagHeight).clip(RoundedCornerShape(4.dp)).clickable { host.onPages(latestPages.addPage(newPageName)) }
                .semantics { contentDescription = newPageName }, contentAlignment = Alignment.Center) {
                Icon(InkloomIcons.Plus, null, Modifier.size(15.dp), tint = MutedInk)
            }
        }
        HorizontalDivider(color = OutlineSoft)
        LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            userScrollEnabled = dragging == null) {
            items(tiles, key = { it.id }) { brush ->
                val picked = brush.id == host.selectedBrushId
                val moving = dragging == brush.id
                Box(Modifier.zIndex(if (moving) 2f else 0f)) {
                    BrushTile(brush, picked, BrushToolKinds.of(brush, host.groupKinds),
                        Modifier.onGloballyPositioned { if (!moving) tileBounds[brush.id] = it.boundsInWindow() }
                            .graphicsLayer { if (moving) { translationX = dragOffset.x; translationY = dragOffset.y; scaleX = 1.08f; scaleY = 1.08f } }
                            // The tap comes first in the chain so the long press, inside it, sees the release
                            // before the tap does and takes it: a held tile opens its menu instead of a tap.
                            .clickable { if (picked) host.onOpenSettings(brush) else host.onSelect(brush) }
                            .pointerInput(brush.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { dragging = brush.id; dragOffset = Offset.Zero },
                                    onDrag = { change, amount -> change.consume(); dragOffset += amount },
                                    onDragEnd = { drop(brush); dragging = null; dragOffset = Offset.Zero },
                                    onDragCancel = { dragging = null; dragOffset = Offset.Zero },
                                )
                            })
                    DropdownMenu(menuBrush == brush.id, { menuBrush = null }) {
                        @Composable fun menuItem(text: String, enabled: Boolean = true, action: () -> Unit) =
                            StudioMenuItem(text = { Text(text) }, enabled = enabled, onClick = { menuBrush = null; action() })
                        val own = brush.format != BrushFormat.SYSTEM
                        menuItem(tr("Settings…", "设置…")) { host.onOpenSettings(brush) }
                        menuItem(tr("Duplicate", "复制")) { duplicate(brush) }
                        menuItem(tr("Rename…", "重命名…"), enabled = own) { renameBrush = brush }
                        menuItem(tr("Icon…", "图标…")) { SubToolSettingsState.brush = brush }
                        menuItem(tr("Export…", "导出…")) { host.onExport(brush) }
                        pages.pages.forEachIndexed { index, page ->
                            if (index != current) menuItem(tr("Move to \"${page.name}\"", "移到「${page.name}」")) {
                                host.onPages(latestPages.moveBrushToPage(brush.id, current, index))
                            }
                        }
                        HorizontalDivider(color = OutlineSoft)
                        menuItem(tr("Remove from this page", "从本页移除")) { host.onPages(latestPages.removeBrush(current, brush.id)) }
                        if (own) menuItem(tr("Delete brush…", "删除笔刷…")) { deleteBrush = brush }
                    }
                }
            }
            item(key = "add") {
                val addLabel = tr("Add brush", "添加笔刷")
                Box {
                    Box(Modifier.fillMaxWidth().height(TILE_HEIGHT).clip(TileShape).border(1.dp, OutlineSoft, TileShape)
                        .clickable { addMenu = true }.semantics { contentDescription = addLabel },
                        contentAlignment = Alignment.Center) {
                        Icon(InkloomIcons.Plus, null, Modifier.size(18.dp), tint = MutedInk)
                    }
                    DropdownMenu(addMenu, { addMenu = false }) {
                        StudioMenuItem(text = { Text(tr("New brush", "新建笔刷")) }, onClick = { addMenu = false; newBrush() })
                        StudioMenuItem(text = { Text(tr("Import from files…", "从文件导入…")) }, onClick = {
                            addMenu = false
                            importInto = current to host.stored.mapTo(mutableSetOf()) { it.id }
                            host.onImport()
                        })
                        StudioMenuItem(text = { Text(tr("Add from library…", "从笔刷库添加…")) }, onClick = { addMenu = false; pickFromLibrary = true })
                    }
                }
            }
        }
    }

    renamePage?.let { index ->
        NameDialog(tr("Rename page", "重命名页面"), pages.pages.getOrNull(index)?.name.orEmpty(), { renamePage = null }) { name ->
            host.onPages(latestPages.renamePage(index, name)); renamePage = null
        }
    }
    renameBrush?.let { brush ->
        NameDialog(tr("Rename brush", "重命名笔刷"), brush.name, { renameBrush = null }) { name ->
            val trimmed = name.trim().take(80)
            if (trimmed.isNotEmpty()) host.onReplaceStored(host.stored.map { if (it.id == brush.id) it.copy(name = trimmed) else it })
            renameBrush = null
        }
    }
    deleteBrush?.let { brush ->
        AlertDialog(onDismissRequest = { deleteBrush = null },
            title = { Text(tr("Delete \"${brush.name}\"?", "删除「${brush.name}」？")) },
            text = { Text(tr("The brush is removed from the library and from every page.", "笔刷会从笔刷库和所有页面中删除。")) },
            confirmButton = { TextButton(onClick = {
                host.onPages(latestPages.forget(brush.id)); host.onDeleteBrush(brush.id); deleteBrush = null
            }) { Text(tr("Delete", "删除")) } },
            dismissButton = { TextButton(onClick = { deleteBrush = null }) { Text(tr("Cancel", "取消")) } })
    }
    if (pickFromLibrary) LibraryPicker(host.library.filterNot { it.hidden }, pages.pages.getOrNull(current)?.brushIds.orEmpty().toSet(),
        onDismiss = { pickFromLibrary = false }) { brush ->
        host.onPages(latestPages.let { if (brush.id in it.currentPage?.brushIds.orEmpty()) it.removeBrush(current, brush.id) else it.addBrush(current, brush.id) })
    }
    SubToolSettingsState.brush?.let { editing -> SubToolSettingsDialog(editing) { SubToolSettingsState.brush = null } }
}

/** One brush as a tile: its icon over its name, outlined when it is the brush in use. */
@Composable
private fun BrushTile(brush: ImportedBrush, picked: Boolean, kind: BrushToolKind?, modifier: Modifier) {
    Column(modifier.fillMaxWidth().height(TILE_HEIGHT).clip(TileShape)
        .background(if (picked) SageContainer else Color.Transparent)
        .border(1.dp, if (picked) Accent else OutlineSoft, TileShape)
        .semantics { contentDescription = brush.name; selected = picked }
        .padding(horizontal = 2.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
        Text(brush.name, color = Ink, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
        // A brush given its own icon shows that; the others their kind's.
        val look = SubToolLooks.look(androidx.compose.ui.platform.LocalContext.current, brush.id)
        Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
            if (SubToolIcons.icon(look.icon) != null) SubToolIconBadge(brush)
            else Icon(brushKindIcon(kind ?: BrushToolKind.BRUSH), null, Modifier.size(16.dp), tint = MutedInk)
        }
    }
}

/** Every brush in the library, searchable; a tap puts it on the page or takes it off. */
@Composable
private fun LibraryPicker(brushes: List<ImportedBrush>, onPage: Set<String>, onDismiss: () -> Unit, onToggle: (ImportedBrush) -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(brushes, query) {
        val q = query.trim()
        brushes.filter { q.isEmpty() || it.name.contains(q, true) || it.groupName.contains(q, true) }.sortedBy { it.groupName.lowercase() }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(tr("Add from library", "从笔刷库添加")) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text(tr("Search brushes", "搜索笔刷")) })
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(shown, key = { it.id }) { brush ->
                        val there = app.inkloom.brushpresetv5.BrushInPlaceEdit.visibleId(brush.id) in onPage
                        Row(Modifier.fillMaxWidth().height(40.dp).clickable { onToggle(brush) }.padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (there) InkloomIcons.Check else InkloomIcons.Plus, null, Modifier.size(16.dp), tint = if (there) Accent else MutedInk)
                            Spacer(Modifier.width(8.dp))
                            Text(brush.name, Modifier.weight(1f), color = Ink, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(brush.groupName, color = MutedInk, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } })
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

private val TILE_HEIGHT = PanelMetrics.BrushTileHeight
private val TileShape = RoundedCornerShape(4.dp)
