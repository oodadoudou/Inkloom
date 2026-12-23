package app.inkloom.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.importer.BrushLibraryInventory
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushCategory
import app.inkloom.settings.BrushPackNode
import app.inkloom.settings.BrushPlace
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.settings.BrushTree
import app.inkloom.settings.BrushTreeMigration
import app.inkloom.settings.BrushTreeNames
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer
import java.util.UUID

/** The factory brush groups, in the order the library has always listed them. */
internal val FactoryBrushGroups = listOf(SystemBrushCatalog.PAINT_BLEND_GROUP, "Pen", "Pencil", "Crayon", "Brush", "Watercolor", "Erasers",
    "Airbrush", "Effect", "Hatching", "Pattern", "Clothing", "Plant", "Landscape", "Blend", "Liquify")

/** A factory brush group's name in the user's language. */
internal fun factoryGroupLabel(group: String, language: UiLanguage): String = when (group) {
    "Pen" -> language.text("Pen", "钢笔"); "Pencil" -> language.text("Pencil", "铅笔"); "Crayon" -> language.text("Crayon", "蜡笔")
    "Watercolor" -> language.text("Watercolor", "水彩"); "Brush" -> language.text("Brush", "画笔"); "Decoration" -> language.text("Decoration", "装饰")
    "Effect" -> language.text("Effect", "效果"); "Hatching" -> language.text("Hatching", "排线"); "Pattern" -> language.text("Pattern", "花纹")
    "Clothing" -> language.text("Clothing", "服饰"); "Plant" -> language.text("Plant", "植物"); "Landscape" -> language.text("Landscape", "风景")
    "Blend" -> language.text("Blend", "混色"); "Liquify" -> language.text("Liquify", "液化"); "Airbrush" -> language.text("Airbrush", "喷枪")
    "Erasers" -> language.text("Erasers", "橡皮"); SystemBrushCatalog.PAINT_BLEND_GROUP -> language.text("Paint Blend", "颜料混合")
    else -> group
}

/** One of Basic's kinds in the user's language. */
internal fun basicKindLabel(kind: String, language: UiLanguage): String = when (kind) {
    "pencil" -> language.text("Pencil", "铅笔"); "airbrush" -> language.text("Airbrush", "喷枪"); "brush" -> language.text("Brush", "画笔")
    "watercolor" -> language.text("Watercolor", "水彩笔"); "marker" -> language.text("Marker", "马克笔"); "eraser" -> language.text("Eraser", "橡皮擦")
    "blur" -> language.text("Blur / Smudge", "模糊/涂抹"); "effect" -> language.text("Effect", "特效笔"); "scatter" -> language.text("Scatter", "散布")
    "binary" -> language.text("Binary", "二值")
    else -> kind
}

internal fun brushTreeNames(language: UiLanguage) = BrushTreeNames(
    basic = language.text("Basic", "基本"), mine = language.text("My brushes", "我的笔刷"), everyday = language.text("Basic", "基本"),
    mixing = language.text("Paint mixing", "颜料混合"), binary = language.text("Binary", "二值"), more = language.text("More", "更多"),
    kind = { basicKindLabel(it, language) },
) { factoryGroupLabel(it, language) }

/** The factory brushes the panel offers: the paint-blend set only with fluid painting on. */
internal fun factoryBrushesShown(settings: AppSettings): List<ImportedBrush> =
    systemBrushCatalog().filter { settings.fluidPainting || it.groupName != SystemBrushCatalog.PAINT_BLEND_GROUP }

/**
 * The brush tree as saved, or the first one made from the old pages and groups when none is saved
 * yet; imported brushes never filed go into My brushes. [stored] are the user's brush records.
 */
internal fun resolveBrushTree(settings: AppSettings, stored: List<ImportedBrush>, registeredGroups: List<String>): BrushTree {
    val imported = BrushLibraryInventory.importedUsable(stored)
    val names = brushTreeNames(settings.language)
    val shown = factoryBrushesShown(settings)
    val shownIds = shown.mapTo(mutableSetOf()) { brush -> brush.id }
    return (BrushTree.decode(settings.brushTree)?.let { BrushTreeMigration.repair(BrushTreeMigration.upgrade(it, names, shownIds), names, shownIds) }
        ?: BrushTreeMigration.build(settings.brushPages, shown, imported, registeredGroups, names, FactoryBrushGroups))
        .ensureTops(names).withUnfiled(imported)
}

/** Whether [category]'s add tile comes after its sub-categories: it shows none of its own brushes but has sub-categories. */
internal fun addTileAfterSubCategories(tree: BrushTree, category: BrushCategory, library: Map<String, ImportedBrush>): Boolean =
    category.children.isNotEmpty() && tree.brushes(category.id, library).isEmpty()

/** What the brushes panel shows and changes: the library, the tree, and the brush in use. */
internal class BrushTreeHost(
    /** Every brush the panel may show: the factory catalog and the user's own records. */
    val library: List<ImportedBrush>,
    /** The user's own records, as stored; new and copied brushes are added to these. */
    val stored: List<ImportedBrush>,
    val tree: BrushTree,
    val onTree: (BrushTree) -> Unit,
    val selectedBrushId: String?,
    val groupKinds: Map<String, BrushToolKind>,
    val onSelect: (ImportedBrush) -> Unit,
    val onOpenSettings: (ImportedBrush) -> Unit,
    val onReplaceStored: (List<ImportedBrush>) -> Unit,
    val onDeleteBrushes: (Set<String>) -> Unit,
    val onExport: (ImportedBrush) -> Unit,
    /** Writes a pack (brushes by id) to a file the user picks, named after it. */
    val onExportPack: (BrushPackNode) -> Unit,
    /** Opens the file picker for brush files and packs; they land in the open category. */
    val onImportFiles: () -> Unit,
    /** Opens the folder picker; the folder's brushes land in the open category, its sub-folders below it. */
    val onImportFolder: () -> Unit,
    val importFailureCount: Int = 0,
    val onOpenImportFailures: () -> Unit = {},
)

/** Where a picked category goes, for the destination list. */
private enum class Destination { MOVE_BRUSHES, COPY_BRUSHES, NEW_FROM_SELECTION, NEW_CATEGORY, MOVE_CATEGORY }

/**
 * The brushes panel: the top-level categories as tabs, and on the open tab its brushes followed by
 * its sub-categories as group headers that fold. A tap picks a brush, a tap on the picked one opens
 * its settings. Holding a brush selects it; taps then add or remove more, and the bar above offers
 * what to do with them. Holding and dragging moves the selection onto a header or a tab.
 */
@Composable
internal fun BrushTreePane(host: BrushTreeHost, modifier: Modifier = Modifier) {
    val tree = host.tree
    val latestTree by rememberUpdatedState(tree)
    val library = remember(host.library) { host.library.associateBy { it.id } }
    val top = tree.openTop ?: tree.tops.firstOrNull() ?: return
    val openId = tree.openCategory?.id
    val tileBounds = remember { mutableMapOf<BrushPlace, Rect>() }
    val headerBounds = remember { mutableMapOf<String, Rect>() }
    val tabBounds = remember { mutableMapOf<String, Rect>() }
    var selection by remember { mutableStateOf(emptySet<BrushPlace>()) }
    val selecting = selection.isNotEmpty()
    var dragging by remember { mutableStateOf<BrushPlace?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var categoryMenu by remember { mutableStateOf<String?>(null) }
    var paneMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<NameRequest?>(null) }
    var destination by remember { mutableStateOf<Pair<Destination, String?>?>(null) }
    var confirmDeleteCategory by remember { mutableStateOf<BrushCategory?>(null) }
    var renameBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    var deleteBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    var pickFromLibrary by remember { mutableStateOf(false) }
    val newBrushName = tr("New brush", "新笔刷")
    val createdHere = tr("Created in Inkloom", "在 Inkloom 中创建")
    val copySuffix = tr("copy", "副本")
    val newCategoryTitle = tr("New category", "新建分类")
    val renameCategoryTitle = tr("Rename category", "重命名分类")
    val newTabTitle = tr("New tab", "新建标签页")
    val brushesName = tr("Brushes", "笔刷")

    fun update(next: BrushTree) { if (next !== latestTree) host.onTree(next) }
    /** A new category inside [parent] (a tab when null), shown at once. */
    fun addAndOpen(parent: String?, name: String) {
        val id = BrushTree.newId()
        update(latestTree.addCategory(parent, name, id).select(id))
    }
    fun leaveSelection() { selection = emptySet(); dragging = null; dragOffset = Offset.Zero }
    BackHandler(enabled = selecting) { leaveSelection() }

    val dragPoint = dragging?.let { place -> tileBounds[place]?.center?.plus(dragOffset) }
    val hoveredTab = dragPoint?.let { point -> tabBounds.entries.firstOrNull { it.key != top.id && it.value.contains(point) }?.key }
    // A tab lights while a brush is held over it; it does not open, which would take the held tile away.
    fun drop(place: BrushPlace) {
        val point = tileBounds[place]?.center?.plus(dragOffset) ?: return
        if (dragOffset.getDistance() < 12f) return
        val moving = selection.ifEmpty { setOf(place) }
        val onHeader = headerBounds.entries.firstOrNull { it.value.contains(point) }?.key
        val onTab = tabBounds.entries.firstOrNull { it.value.contains(point) }?.key
        val onTile = tileBounds.entries.firstOrNull { it.key !in moving && it.value.contains(point) }?.key
        when {
            onHeader != null -> { update(latestTree.moveBrushes(moving, onHeader)); leaveSelection() }
            onTab != null -> { update(latestTree.moveBrushes(moving, onTab)); leaveSelection() }
            onTile != null && moving.size == 1 && onTile.categoryId == place.categoryId -> {
                val ids = latestTree.find(place.categoryId)?.brushIds.orEmpty()
                update(latestTree.moveBrushWithin(place.categoryId, ids.indexOf(place.brushId), ids.indexOf(onTile.brushId))); leaveSelection()
            }
            onTile != null -> {
                val at = latestTree.find(onTile.categoryId)?.brushIds?.indexOf(onTile.brushId)
                update(latestTree.moveBrushes(moving, onTile.categoryId, at)); leaveSelection()
            }
        }
    }
    fun duplicate(place: BrushPlace, brush: ImportedBrush) {
        val copyId = UUID.randomUUID().toString()
        val updated = BrushGroupDrop.into(host.stored, host.library.filter { it.format == BrushFormat.SYSTEM },
            setOf(brush.id), brush.groupName, copy = true, copySuffix) { copyId }
        host.onReplaceStored(updated)
        val at = latestTree.find(place.categoryId)?.brushIds?.indexOf(app.inkloom.brushpresetv5.BrushInPlaceEdit.visibleId(brush.id))?.takeIf { it >= 0 }?.plus(1)
        update(latestTree.addBrushes(place.categoryId, listOf(copyId), at))
        updated.firstOrNull { it.id == copyId }?.let(host.onSelect)
    }
    fun newBrush(categoryId: String) {
        val created = BrushPresetV5Import.createUserRecord(ImportedBrush(name = newBrushName, format = BrushFormat.INKLOOM,
            compatibility = Compatibility.COMPLETE, sizeBytes = 0L, report = listOf(createdHere)))
        host.onReplaceStored(host.stored + created)
        update(latestTree.addBrushes(categoryId, listOf(created.id)))
        host.onSelect(created); host.onOpenSettings(created)
    }
    fun selectionPack(): BrushPackNode {
        val ids = selection.map { it.brushId }.distinct()
        return BrushPackNode(latestTree.find(selection.first().categoryId)?.name ?: brushesName, ids)
    }

    androidx.compose.foundation.layout.Column(modifier.background(Paper).testTag(BrushTreeTag)) {
        if (selecting) SelectionBar(selection.size,
            onNewCategory = { destination = Destination.NEW_FROM_SELECTION to null },
            onMove = { destination = Destination.MOVE_BRUSHES to null },
            onCopy = { destination = Destination.COPY_BRUSHES to null },
            onRemove = { update(latestTree.removeBrushes(selection)); leaveSelection() },
            onExport = { host.onExportPack(selectionPack()); leaveSelection() },
            onDone = ::leaveSelection,
            more = selection.singleOrNull()?.let { place -> library[app.inkloom.brushpresetv5.BrushInPlaceEdit.recordId(place.brushId)] ?: library[place.brushId] }?.let { brush ->
                {
                    Box {
                        BarIcon(InkloomIcons.More, tr("More for this brush", "此笔刷的更多操作")) { moreMenu = true }
                        val own = brush.format != BrushFormat.SYSTEM
                        val place = selection.single()
                        IconMenu(moreMenu, { moreMenu = false }, listOf(
                            IconAction(InkloomIcons.Sliders, tr("Settings", "设置")) { host.onOpenSettings(brush) },
                            IconAction(InkloomIcons.Copy, tr("Duplicate", "复制笔刷")) { duplicate(place, brush); leaveSelection() },
                            IconAction(InkloomIcons.Rename, tr("Rename", "重命名"), own) { renameBrush = brush },
                            IconAction(InkloomIcons.Image, tr("Icon", "图标")) { SubToolSettingsState.brush = brush },
                            IconAction(InkloomIcons.Upload, tr("Export", "导出")) { host.onExport(brush) },
                            IconAction(InkloomIcons.Trash, tr("Delete brush", "删除笔刷"), own) { deleteBrush = brush },
                        ))
                    }
                }
            })
        // The tabs: a tap opens one, holding one offers its menu; "+" makes a new tab.
        Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                tree.tops.forEach { category ->
                    val shown = category.id == top.id
                    Box {
                        Text(category.name, Modifier.height(PanelMetrics.BrushPageTagHeight).clip(RoundedCornerShape(4.dp))
                            .background(if (shown || hoveredTab == category.id) SageContainer else Color.Transparent)
                            .border(1.dp, if (shown) Accent else Color.Transparent, RoundedCornerShape(4.dp))
                            .onGloballyPositioned { tabBounds[category.id] = it.boundsInWindow() }
                            .semantics { contentDescription = category.name; selected = shown }
                            .combinedClickable(onClick = { update(latestTree.select(category.id)) }, onLongClick = { categoryMenu = category.id })
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                            color = if (shown) Ink else MutedInk, fontSize = 12.sp, maxLines = 1)
                        CategoryMenu(category, categoryMenu == category.id, tree, { categoryMenu = null },
                            onNewSub = { naming = NameRequest(newCategoryTitle) { name -> addAndOpen(category.id, name) } },
                            onRename = { naming = NameRequest(renameCategoryTitle, category.name) { name -> update(latestTree.rename(category.id, name)) } },
                            onMoveTo = { destination = Destination.MOVE_CATEGORY to category.id },
                            onExport = { latestTree.packOf(category.id)?.let(host.onExportPack) },
                            onDelete = { confirmDeleteCategory = category },
                            onUpdate = ::update)
                    }
                }
                BarIcon(InkloomIcons.Plus, newTabTitle, PanelMetrics.BrushPageTagHeight) { naming = NameRequest(newTabTitle) { name -> addAndOpen(null, name) } }
            }
            Box {
                BarIcon(InkloomIcons.More, tr("Brushes menu", "笔刷菜单")) { paneMenu = true }
                val here = tree.openCategory?.name.orEmpty()
                IconMenu(paneMenu, { paneMenu = false }, listOfNotNull(
                    IconAction(InkloomIcons.Download, tr("Import brushes or a pack into \"$here\"", "导入笔刷或笔刷包到「$here」"), run = host.onImportFiles),
                    IconAction(InkloomIcons.FolderImport, tr("Import a folder into \"$here\"", "导入文件夹到「$here」"), run = host.onImportFolder),
                    IconAction(InkloomIcons.FolderAdd, tr("New category in \"$here\"", "在「$here」中新建分类")) {
                        val parent = tree.openCategory?.id ?: BrushTree.MINE
                        naming = NameRequest(newCategoryTitle) { name -> addAndOpen(parent, name) }
                    },
                    IconAction(InkloomIcons.Brushes, tr("Add from library", "从笔刷库添加")) { pickFromLibrary = true },
                    if (host.importFailureCount == 0) null
                    else IconAction(InkloomIcons.Alert, tr("Import failures (${host.importFailureCount})", "导入失败（${host.importFailureCount}）"), run = host.onOpenImportFailures),
                ))
            }
        }
        HorizontalDivider(color = OutlineSoft)
        LazyVerticalGrid(GridCells.Adaptive(PanelMetrics.BrushTileMinWidth), Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
            userScrollEnabled = dragging == null) {
            fun LazyGridScope.section(category: BrushCategory, depth: Int) {
                if (depth > 0) item(key = "h:${category.id}", span = { GridItemSpan(maxLineSpan) }) {
                    Box {
                        androidx.compose.runtime.DisposableEffect(category.id) { onDispose { headerBounds.remove(category.id) } }
                        CategoryHeader(category, tree.brushes(category.id, library).size, depth, open = category.id == openId,
                            hovered = dragPoint != null && headerBounds[category.id]?.contains(dragPoint) == true,
                            modifier = Modifier.onGloballyPositioned { headerBounds[category.id] = it.boundsInWindow() },
                            onOpen = { update(latestTree.select(category.id)) },
                            onFold = { update(latestTree.setCollapsed(category.id, !category.collapsed)) },
                            onMenu = { categoryMenu = category.id })
                        CategoryMenu(category, categoryMenu == category.id, tree, { categoryMenu = null },
                            onNewSub = { naming = NameRequest(newCategoryTitle) { name -> addAndOpen(category.id, name) } },
                            onRename = { naming = NameRequest(renameCategoryTitle, category.name) { name -> update(latestTree.rename(category.id, name)) } },
                            onMoveTo = { destination = Destination.MOVE_CATEGORY to category.id },
                            onExport = { latestTree.packOf(category.id)?.let(host.onExportPack) },
                            onDelete = { confirmDeleteCategory = category },
                            onUpdate = ::update)
                    }
                }
                if (depth > 0 && category.collapsed) return
                tree.brushes(category.id, library).forEach { brush ->
                    val place = BrushPlace(category.id, app.inkloom.brushpresetv5.BrushInPlaceEdit.visibleId(brush.id))
                    item(key = "${category.id}:${brush.id}") {
                        val picked = brush.id == host.selectedBrushId
                        val moving = dragging == place
                        val chosen = place in selection
                        // A tile scrolled away or on another tab no longer catches a drop.
                        androidx.compose.runtime.DisposableEffect(place) { onDispose { tileBounds.remove(place) } }
                        BrushTreeTile(brush, picked, chosen, selecting, BrushToolKinds.of(brush, host.groupKinds),
                            Modifier.zIndex(if (moving) 2f else 0f)
                                .onGloballyPositioned { if (!moving) tileBounds[place] = it.boundsInWindow() }
                                .graphicsLayer { if (moving) { translationX = dragOffset.x; translationY = dragOffset.y; scaleX = 1.08f; scaleY = 1.08f } }
                                // The tap comes first so the long press inside it sees the release first and takes it.
                                .clickable {
                                    when {
                                        selecting -> selection = if (chosen) selection - place else selection + place
                                        picked -> host.onOpenSettings(brush)
                                        else -> host.onSelect(brush)
                                    }
                                }
                                .pointerInput(place) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { selection = selection + place; dragging = place; dragOffset = Offset.Zero },
                                        onDrag = { change, amount -> change.consume(); dragOffset += amount },
                                        onDragEnd = { drop(place); dragging = null; dragOffset = Offset.Zero },
                                        onDragCancel = { dragging = null; dragOffset = Offset.Zero },
                                    )
                                })
                    }
                }
                // The category the user is on ends with a tile that adds a brush to it: after its brushes, or after its
                // sub-categories when it has none of its own (Basic), so a short panel opens on brushes, not on the tile.
                val addTile = category.id == openId && !selecting
                val addLast = addTileAfterSubCategories(tree, category, library)
                fun LazyGridScope.add() = item(key = "add:${category.id}") { AddTile(onNew = { newBrush(category.id) },
                    onImport = host.onImportFiles, onLibrary = { pickFromLibrary = true }) }
                if (addTile && !addLast) add()
                category.children.forEach { section(it, depth + 1) }
                if (addTile && addLast) add()
            }
            section(top, 0)
        }
    }

    naming?.let { request ->
        NameDialog(request.title, request.initial, { naming = null }) { name -> request.done(name); naming = null }
    }
    destination?.let { (kind, subject) ->
        DestinationDialog(tree, kind, subject, onDismiss = { destination = null }) { target ->
            destination = null
            when (kind) {
                Destination.MOVE_BRUSHES -> target?.let { update(latestTree.moveBrushes(selection, it)); leaveSelection() }
                Destination.COPY_BRUSHES -> target?.let { update(latestTree.copyBrushes(selection, it)); leaveSelection() }
                Destination.NEW_FROM_SELECTION -> {
                    val chosen = selection
                    naming = NameRequest(newCategoryTitle) { name -> update(latestTree.newCategoryFrom(chosen, target, name)); leaveSelection() }
                }
                Destination.NEW_CATEGORY -> naming = NameRequest(newCategoryTitle) { name -> addAndOpen(target, name) }
                Destination.MOVE_CATEGORY -> subject?.let { id ->
                    val siblings = target?.let { latestTree.find(it)?.children?.size } ?: latestTree.tops.size
                    update(latestTree.move(id, target, siblings))
                }
            }
        }
    }
    confirmDeleteCategory?.let { category ->
        val deletable = remember(tree, host.stored, category.id) { deletableWith(tree, category.id, host.stored) }
        DeleteCategoryDialog(category.name, deletable.size, onDismiss = { confirmDeleteCategory = null }) { withBrushes ->
            val own = host.stored.mapTo(mutableSetOf()) { app.inkloom.brushpresetv5.BrushInPlaceEdit.visibleId(it.id) }
            val doomed = if (withBrushes) deletable else emptySet()
            update(latestTree.delete(category.id) { it in own && it !in doomed })
            if (doomed.isNotEmpty()) host.onDeleteBrushes(doomed)
            confirmDeleteCategory = null; leaveSelection()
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
            text = { Text(tr("The brush is removed from the library and from every category.", "笔刷会从笔刷库和所有分类中删除。")) },
            confirmButton = { TextButton(onClick = {
                update(latestTree.forget(brush.id)); host.onDeleteBrushes(setOf(brush.id)); deleteBrush = null; leaveSelection()
            }) { Text(tr("Delete", "删除")) } },
            dismissButton = { TextButton(onClick = { deleteBrush = null }) { Text(tr("Cancel", "取消")) } })
    }
    if (pickFromLibrary) {
        val target = tree.openCategory?.id ?: BrushTree.MINE
        LibraryPicker(host.library.filterNot { it.hidden }, tree.find(target)?.brushIds.orEmpty().toSet(), onDismiss = { pickFromLibrary = false }) { brush ->
            val id = app.inkloom.brushpresetv5.BrushInPlaceEdit.visibleId(brush.id)
            update(if (id in latestTree.find(target)?.brushIds.orEmpty()) latestTree.removeBrushes(listOf(BrushPlace(target, id)))
                else latestTree.addBrushes(target, listOf(id)))
        }
    }
    SubToolSettingsState.brush?.let { editing -> SubToolSettingsDialog(editing) { SubToolSettingsState.brush = null } }
}

/**
 * The user's own brushes that go when [categoryId] is deleted with its brushes. Brushes also filed in
 * another category stay, and so do the factory's, edited or not.
 */
internal fun deletableWith(tree: BrushTree, categoryId: String, stored: List<ImportedBrush>): Set<String> {
    val own = stored.filterNot(app.inkloom.brushpresetv5.BrushInPlaceEdit::isInPlaceRecord).mapTo(mutableSetOf()) { it.id }
    return tree.brushesOnlyIn(categoryId).filterTo(mutableSetOf()) { it in own }
}

/** Asks before a category is deleted, and whether the [brushCount] brushes that sit only in it go too; they stay unless ticked. */
@Composable
internal fun DeleteCategoryDialog(name: String, brushCount: Int, onDismiss: () -> Unit, onDelete: (withBrushes: Boolean) -> Unit) {
    var withBrushes by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(tr("Delete \"$name\"?", "删除分类「$name」？")) },
        text = {
            Column {
                Text(if (withBrushes) tr("The category, its sub-categories and the brushes in them are deleted. This cannot be undone. Brushes that are also in another category, and Inkloom's own, stay.",
                        "分类、子分类和里面的笔刷都会删除，不能撤销。同时放在其他分类里的笔刷和自带笔刷会保留。")
                    else tr("The category and its sub-categories are deleted. Their brushes stay in the library; your own brushes that sit nowhere else go to My brushes.",
                        "分类及其子分类会被删除。其中的笔刷仍保留在笔刷库中；不在其他分类里的自己的笔刷会放进「我的笔刷」。"))
                if (brushCount > 0) Row(Modifier.fillMaxWidth().padding(top = 8.dp)
                    .toggleable(withBrushes, role = Role.Checkbox) { withBrushes = it }, verticalAlignment = Alignment.CenterVertically) {
                    StudioCheckbox(withBrushes, null)
                    Text(tr("Also delete the brushes in it ($brushCount)", "连同里面的 $brushCount 支笔刷一起删除"))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onDelete(withBrushes) }) { Text(tr("Delete", "删除")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** A name to ask for, the text it starts with, and what to do with it. */
private class NameRequest(val title: String, val initial: String = "", val done: (String) -> Unit)

/** The bar over the panel while brushes are selected: what to do with them. */
@Composable
private fun SelectionBar(
    count: Int, onNewCategory: () -> Unit, onMove: () -> Unit, onCopy: () -> Unit, onRemove: () -> Unit, onExport: () -> Unit,
    onDone: () -> Unit, more: (@Composable () -> Unit)?,
) {
    val actions = listOf(
        IconAction(InkloomIcons.FolderAdd, tr("New category", "新建分类"), run = onNewCategory),
        IconAction(InkloomIcons.FolderMove, tr("Move to", "移动到"), run = onMove),
        IconAction(InkloomIcons.FolderCopy, tr("Copy to", "复制到"), run = onCopy),
        IconAction(InkloomIcons.FolderRemove, tr("Remove from this category", "从此分类移除"), run = onRemove),
        IconAction(InkloomIcons.Upload, tr("Export as brush pack", "导出为笔刷包"), run = onExport),
    )
    val counted = tr("$count selected", "已选 $count 支")
    Row(Modifier.fillMaxWidth().height(34.dp).background(SageContainer).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        HoverTooltip(counted) {
            Text("$count", Modifier.padding(horizontal = 5.dp).semantics { contentDescription = counted }, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
        // Equal shares of the bar, so the narrowest panel still shows every one.
        @Composable fun slot(content: @Composable () -> Unit) =
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { content() }
        actions.forEach { slot { BarIcon(it.icon, it.label, tint = Ink, onClick = it.run) } }
        more?.let { slot(it) }
        slot { BarIcon(InkloomIcons.Check, tr("Done", "完成"), tint = Accent, onClick = onDone) }
    }
}

/** One thing to do, shown as its icon and named by [label] on hover and to a screen reader. */
private class IconAction(val icon: ImageVector, val label: String, val enabled: Boolean = true, val run: () -> Unit)

/** A pop-up of [actions] as icons, four to a row. */
@Composable
private fun IconMenu(expanded: Boolean, onDismiss: () -> Unit, actions: List<IconAction>) {
    DropdownMenu(expanded, onDismiss) {
        actions.chunked(4).forEach { row ->
            Row(Modifier.padding(horizontal = 4.dp)) {
                row.forEach { action -> BarIcon(action.icon, action.label, 38.dp, if (action.enabled) Ink else MutedInk.copy(alpha = .35f), action.enabled) { onDismiss(); action.run() } }
            }
        }
    }
}

/** An icon-only button that shows its name while the pen or mouse rests on it, or a finger holds it. */
@Composable
private fun BarIcon(icon: ImageVector, label: String, size: Dp = 28.dp, tint: Color = MutedInk, enabled: Boolean = true, onClick: () -> Unit) {
    HoverTooltip(label) {
        Box(Modifier.size(size).clip(RoundedCornerShape(4.dp)).clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = label },
            contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(if (size > 30.dp) 20.dp else 16.dp), tint = tint) }
    }
}

/** A sub-category's header: it folds, opens (imports and new brushes go to the open one) and holds its menu. */
@Composable
private fun CategoryHeader(category: BrushCategory, count: Int, depth: Int, open: Boolean, hovered: Boolean, modifier: Modifier,
                           onOpen: () -> Unit, onFold: () -> Unit, onMenu: () -> Unit) {
    val label = "${tr("Brush category", "笔刷类别")} ${category.name}"
    val fold = if (category.collapsed) tr("Expand", "展开") else tr("Collapse", "折叠")
    Row(modifier.fillMaxWidth().height(30.dp).padding(start = ((depth - 1) * 12).dp).clip(RoundedCornerShape(4.dp))
        .background(when { hovered -> SageContainer; open -> SageContainer.copy(alpha = .6f); else -> Color.Transparent })
        .combinedClickable(onClick = onOpen, onLongClick = onMenu)
        .semantics { contentDescription = label; selected = open },
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(RoundedCornerShape(4.dp)).clickable(onClick = onFold)
            .semantics { contentDescription = "$fold ${category.name}" },
            contentAlignment = Alignment.Center) {
            Icon(InkloomIcons.ChevronDown, null, Modifier.size(14.dp).rotate(if (category.collapsed) -90f else 0f), tint = MutedInk)
        }
        Text(category.name, Modifier.weight(1f), color = if (open) Ink else MutedInk, fontSize = 12.sp,
            fontWeight = if (open) FontWeight.Medium else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count > 0) Text("$count", color = MutedInk, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 4.dp))
        BarIcon(InkloomIcons.More, tr("${category.name} menu", "${category.name} 菜单"), onClick = onMenu)
    }
}

/** What can be done with a category, as icons: new sub-category, rename, reorder, move, export and delete. */
@Composable
private fun CategoryMenu(category: BrushCategory, expanded: Boolean, tree: BrushTree, onDismiss: () -> Unit,
                         onNewSub: () -> Unit, onRename: () -> Unit, onMoveTo: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit,
                         onUpdate: (BrushTree) -> Unit) {
    val fixed = category.id == BrushTree.BASIC || category.id == BrushTree.MINE
    val parent = tree.parentId(category.id)
    val siblings = parent?.let { tree.find(it)?.children } ?: tree.tops
    val index = siblings.indexOfFirst { it.id == category.id }
    val tab = parent == null
    val firstMovable = if (tab) 1 else 0
    val lastMovable = if (tab) siblings.lastIndex - 1 else siblings.lastIndex
    IconMenu(expanded, onDismiss, listOf(
        IconAction(InkloomIcons.FolderAdd, tr("New sub-category", "新建子分类"), tree.depth(category.id) < BrushTree.MAX_DEPTH, onNewSub),
        IconAction(InkloomIcons.Rename, tr("Rename", "重命名"), run = onRename),
        IconAction(if (tab) InkloomIcons.ChevronLeft else InkloomIcons.ChevronUp, if (tab) tr("Move left", "左移") else tr("Move up", "上移"),
            !fixed && index > firstMovable) { onUpdate(tree.move(category.id, parent, index - 1)) },
        IconAction(if (tab) InkloomIcons.ChevronRight else InkloomIcons.ChevronDown, if (tab) tr("Move right", "右移") else tr("Move down", "下移"),
            !fixed && index < lastMovable) { onUpdate(tree.move(category.id, parent, index + 1)) },
        IconAction(InkloomIcons.FolderMove, tr("Move to", "移动到"), !fixed, onMoveTo),
        IconAction(InkloomIcons.Upload, tr("Export as brush pack", "导出为笔刷包"), run = onExport),
        IconAction(InkloomIcons.Trash, tr("Delete category", "删除分类"), !fixed, onDelete),
    ))
}

/**
 * Where to: every category, indented by level. Moving brushes needs a category; a new category or a
 * category being moved may also go to the tabs, and never below the deepest level allowed.
 */
@Composable
private fun DestinationDialog(tree: BrushTree, kind: Destination, subject: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val moving = subject?.let(tree::find)
    val extra = moving?.let { tree.height(it) + 1 } ?: 1
    val title = when (kind) {
        Destination.MOVE_BRUSHES -> tr("Move to", "移动到")
        Destination.COPY_BRUSHES -> tr("Copy to", "复制到")
        Destination.NEW_FROM_SELECTION, Destination.NEW_CATEGORY -> tr("Make the new category in", "新分类放在")
        Destination.MOVE_CATEGORY -> tr("Move the category into", "把分类移动到")
    }
    val forCategories = kind == Destination.NEW_FROM_SELECTION || kind == Destination.NEW_CATEGORY || kind == Destination.MOVE_CATEGORY
    val rows = remember(tree) {
        buildList {
            fun walk(category: BrushCategory, depth: Int) { add(category to depth); category.children.forEach { walk(it, depth + 1) } }
            tree.tops.forEach { walk(it, 0) }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (forCategories) item(key = "tabs") {
                    DestinationRow(tr("As a new tab", "作为新标签页"), 0, enabled = true) { onPick(null) }
                }
                items(rows, key = { it.first.id }) { (category, depth) ->
                    val inside = moving != null && tree.path(category.id).any { it.id == moving.id }
                    val enabled = !inside && (!forCategories || depth + extra <= BrushTree.MAX_DEPTH)
                    DestinationRow(category.name, depth, enabled) { onPick(category.id) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun DestinationRow(name: String, depth: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(38.dp).clickable(enabled = enabled, onClick = onClick).padding(start = (8 + depth * 14).dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(InkloomIcons.Folder, null, Modifier.size(15.dp), tint = if (enabled) MutedInk else MutedInk.copy(alpha = .35f))
        Spacer(Modifier.width(8.dp))
        Text(name, color = if (enabled) Ink else MutedInk.copy(alpha = .5f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One brush as a tile: its name over its icon, outlined when in use, ticked when selected. */
@Composable
private fun BrushTreeTile(brush: ImportedBrush, picked: Boolean, chosen: Boolean, selecting: Boolean, kind: BrushToolKind?, modifier: Modifier) {
    val label = "${tr("Brush preset", "笔刷预设")} ${brush.name}"
    Box(modifier) {
        Column(Modifier.fillMaxWidth().height(PanelMetrics.BrushTileHeight).clip(TreeTileShape)
            .background(if (picked || chosen) SageContainer else Color.Transparent)
            .border(if (chosen) 2.dp else 1.dp, if (picked || chosen) Accent else OutlineSoft, TreeTileShape)
            .semantics { contentDescription = label; selected = if (selecting) chosen else picked }
            .padding(horizontal = 2.dp, vertical = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
            Text(brush.name, color = Ink, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            val look = SubToolLooks.look(androidx.compose.ui.platform.LocalContext.current, brush.id)
            Box(Modifier.height(20.dp), contentAlignment = Alignment.Center) {
                if (SubToolIcons.icon(look.icon) != null) SubToolIconBadge(brush)
                else Icon(brushKindIcon(kind ?: BrushToolKind.BRUSH), null, Modifier.size(16.dp), tint = MutedInk)
            }
        }
        if (chosen) Icon(InkloomIcons.Check, null, Modifier.align(Alignment.TopEnd).padding(2.dp).size(12.dp), tint = Accent)
    }
}

/** The last tile of the open category: a new brush, files, or brushes from the library. */
@Composable
private fun AddTile(onNew: () -> Unit, onImport: () -> Unit, onLibrary: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val label = tr("Add brush", "添加笔刷")
    Box {
        HoverTooltip(label) {
            Box(Modifier.fillMaxWidth().height(PanelMetrics.BrushTileHeight).clip(TreeTileShape).border(1.dp, OutlineSoft, TreeTileShape)
                .clickable { menu = true }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                Icon(InkloomIcons.Plus, null, Modifier.size(18.dp), tint = MutedInk)
            }
        }
        IconMenu(menu, { menu = false }, listOf(
            IconAction(InkloomIcons.Brush, tr("New brush", "新建笔刷"), run = onNew),
            IconAction(InkloomIcons.Download, tr("Import from files", "从文件导入"), run = onImport),
            IconAction(InkloomIcons.Brushes, tr("Add from library", "从笔刷库添加"), run = onLibrary),
        ))
    }
}

/** Every brush in the library, searchable; a tap puts it in the category or takes it out. */
@Composable
private fun LibraryPicker(brushes: List<ImportedBrush>, inCategory: Set<String>, onDismiss: () -> Unit, onToggle: (ImportedBrush) -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(brushes, query) {
        val q = query.trim()
        brushes.filter { q.isEmpty() || it.name.contains(q, true) || it.groupName.contains(q, true) }.sortedBy { it.groupName.lowercase() }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(tr("Add from library", "从笔刷库添加")) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text(tr("Search brushes", "搜索笔刷")) })
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(brushes = shown) { brush ->
                        val there = app.inkloom.brushpresetv5.BrushInPlaceEdit.visibleId(brush.id) in inCategory
                        Row(Modifier.fillMaxWidth().height(40.dp).clickable { onToggle(brush) }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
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

private fun androidx.compose.foundation.lazy.LazyListScope.items(brushes: List<ImportedBrush>, content: @Composable (ImportedBrush) -> Unit) =
    items(brushes, key = { it.id }) { content(it) }

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

private val TreeTileShape = RoundedCornerShape(4.dp)

/** Tools whose only choices are brushes: tapped again, they open the brushes panel on their brush, not a pop-up. */
/** Test tag of the brushes panel's tree. */
internal const val BrushTreeTag = "brush-tree"

internal val BrushOnlyTools = setOf(app.inkloom.model.EditorTool.PEN, app.inkloom.model.EditorTool.ERASER,
    app.inkloom.model.EditorTool.SMUDGE, app.inkloom.model.EditorTool.LIQUIFY)
