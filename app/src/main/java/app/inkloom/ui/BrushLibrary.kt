package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.gestures.scrollBy
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.importer.BrushLibraryInventory
import app.inkloom.importer.BrushGroupOperations
import app.inkloom.importer.BrushVersionHistoryStore
import app.inkloom.model.*
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.settings.BrushUsageState
import app.inkloom.ui.theme.*
import java.util.UUID

@Composable
internal fun BrushPanel(
    brushes: List<ImportedBrush>,
    usage: BrushUsageState,
    onUsage: (BrushUsageState) -> Unit,
    registeredGroups: List<String>,
    selectedBrushId: String?,
    requestedGroup: String?,
    settings: AppSettings,
    onClose: () -> Unit,
    onBrushSelected: (ImportedBrush) -> Unit,
    onImportBrushes: (String?) -> Unit,
    onImportBrushFolder: () -> Unit,
    brushImportFailureCount: Int,
    onOpenBrushImportFailures: () -> Unit,
    onBrushGridLayout: (Boolean) -> Unit,
    onBrushCategoryWidth: (Float) -> Unit,
    onExportBrush: (ImportedBrush) -> Unit,
    onUpdateBrush: (ImportedBrush) -> Unit,
    onReplaceBrushes: (List<ImportedBrush>) -> Unit,
    onReplaceGroups: (List<String>) -> Unit,
    onDeleteBrush: (String) -> Unit,
    onReorderBrush: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the Brush Studio on a brush: from its long-press menu, or a new brush. */
    onOpenStudio: (ImportedBrush) -> Unit = {},
    /** Returns a brush to its initial state; a factory brush's in-place record offers this instead of Delete. */
    onResetBrush: (ImportedBrush) -> Unit = { onDeleteBrush(it.id) },
    /** The size each brush draws at, shown at the end of its row. */
    savedSize: (ImportedBrush) -> Float = ImportedBrush::defaultSize,
    /** Groups as tabs over the list whatever the width, as a pop-up beside a tool shows them. */
    groupTabs: Boolean = false,
    /** The group shown on opening, whatever was browsed last: the eraser's pop-up opens on Erasers. */
    openGroup: String? = null,
    /** An extra icon at the end of the header, such as the pop-up's pin. */
    headerAction: (@Composable () -> Unit)? = null,
    /** The current drawing tool's sub tool groups only, and where groups are moved between tools. */
    kinds: BrushLibraryKinds? = null,
) {
    ProcreateBrushLibrary(
        brushes = brushes, usage = usage, onUsage = onUsage, registeredGroups = registeredGroups,
        selectedBrushId = selectedBrushId, requestedGroup = requestedGroup, settings = settings, onClose = onClose,
        onBrushSelected = onBrushSelected, onImportBrushes = onImportBrushes, onImportBrushFolder = onImportBrushFolder,
        brushImportFailureCount = brushImportFailureCount, onOpenBrushImportFailures = onOpenBrushImportFailures,
        onBrushGridLayout = onBrushGridLayout, onBrushCategoryWidth = onBrushCategoryWidth, onExportBrush = onExportBrush,
        onUpdateBrush = onUpdateBrush, onReplaceBrushes = onReplaceBrushes,
        onReplaceGroups = onReplaceGroups, onDeleteBrush = onDeleteBrush, onReorderBrush = onReorderBrush,
        savedSize = savedSize, groupTabs = groupTabs, onOpenStudio = onOpenStudio, onResetBrush = onResetBrush, modifier = modifier,
        openGroup = openGroup, headerAction = headerAction, kinds = kinds,
    )
}

/**
 * The drawing tool the library shows ([current]; every group when null, as for a tool without
 * brushes), which tool each user group belongs to, and where a moved group's new tool is saved.
 */
internal class BrushLibraryKinds(
    val current: BrushToolKind?,
    val assignments: Map<String, BrushToolKind>,
    val onAssignments: (Map<String, BrushToolKind>) -> Unit,
)

internal fun systemBrushCatalog(): List<ImportedBrush> = SystemBrushCatalog.brushes

@Composable
private fun ProcreateBrushLibrary(
    brushes: List<ImportedBrush>,
    usage: BrushUsageState,
    onUsage: (BrushUsageState) -> Unit,
    registeredGroups: List<String>,
    selectedBrushId: String?,
    requestedGroup: String?,
    settings: AppSettings,
    @Suppress("UNUSED_PARAMETER") onClose: () -> Unit,
    onBrushSelected: (ImportedBrush) -> Unit,
    onImportBrushes: (String?) -> Unit,
    onImportBrushFolder: () -> Unit,
    brushImportFailureCount: Int,
    onOpenBrushImportFailures: () -> Unit,
    onBrushGridLayout: (Boolean) -> Unit,
    onBrushCategoryWidth: (Float) -> Unit,
    onExportBrush: (ImportedBrush) -> Unit,
    onUpdateBrush: (ImportedBrush) -> Unit,
    onReplaceBrushes: (List<ImportedBrush>) -> Unit,
    onReplaceGroups: (List<String>) -> Unit,
    onDeleteBrush: (String) -> Unit,
    onReorderBrush: (String, Int) -> Unit,
    savedSize: (ImportedBrush) -> Float,
    groupTabs: Boolean,
    onOpenStudio: (ImportedBrush) -> Unit,
    onResetBrush: (ImportedBrush) -> Unit,
    modifier: Modifier,
    openGroup: String?,
    headerAction: (@Composable () -> Unit)?,
    kinds: BrushLibraryKinds?,
) {
    val registerMaterial = rememberPaletteMaterialRegistration()
    val kind = kinds?.current
    val groupKinds = kinds?.assignments.orEmpty()
    // A factory brush edited in place is hidden while its record stands in its slot.
    val systemBrushes = remember(brushes, settings.fluidPainting) {
        BrushInPlaceEdit.catalog(systemBrushCatalog(), brushes).filter { settings.fluidPainting || it.groupName != SystemBrushCatalog.PAINT_BLEND_GROUP }
    }
    val systemCategories = listOfNotNull(SystemBrushCatalog.PAINT_BLEND_GROUP.takeIf { settings.fluidPainting }, "Pen", "Pencil", "Crayon", "Brush", "Watercolor", "Erasers", "Airbrush", "Effect", "Hatching", "Pattern", "Clothing", "Plant", "Landscape", "Blend", "Liquify")
    val usableImportedBrushes = remember(brushes) { BrushGroupOperations.orderForDisplay(BrushLibraryInventory.importedUsable(brushes)) }
    val importedCategories = remember(usableImportedBrushes, registeredGroups) { BrushGroupOperations.treePaths(usableImportedBrushes, registeredGroups) }
    val manageableCategories = remember(importedCategories) { importedCategories.filterNot { category -> systemCategories.any { it.equals(category, true) } } }
    var collapsedGroupPaths by remember { mutableStateOf(emptySet<String>()) }
    val visibleImportedCategories = remember(importedCategories, collapsedGroupPaths) { importedCategories.filter { path ->
        generateSequence(BrushGroupOperations.parent(path), BrushGroupOperations::parent)
            .none { ancestor -> collapsedGroupPaths.any { it.equals(ancestor, true) } }
    } }
    val ungroupedLabel = tr("Imported", "已导入")
    // A drawing tool's library holds only its own brushes, as the Sub Tool palette does.
    fun ofKind(brush: ImportedBrush) = kind == null || BrushToolKinds.of(brush, groupKinds) == kind
    val kindHasUngrouped = kind != null && usableImportedBrushes.any { it.groupName.isBlank() && ofKind(it) }
    val newBrushName = tr("New brush", "新笔刷")
    val createdInInkloom = tr("Created in Inkloom", "在 Inkloom 中创建")
    val recentCategory = BrushUsageState.RECENT_CATEGORY
    val allLabel = tr("All", "全部")
    // User groups created inside a factory category are real children of that category, not a
    // second folder block appended after every system category. Keep each subtree together so a
    // freshly-created Pencil/Sketching row appears directly below Pencil, matching the brush-set
    // hierarchy used by Procreate.
    fun ordered(groups: List<String>): List<String> {
        val inside = systemCategories.flatMap { system ->
            listOf(system) + groups.filter { !it.equals(system, true) && BrushGroupOperations.isWithin(it, system) }
        }
        val standalone = groups.filter { group -> systemCategories.none { BrushGroupOperations.isWithin(group, it) } }
        if (kind != null) return (BrushToolKinds.groupsOf(kind, inside + standalone, groupKinds) +
            listOfNotNull(ungroupedLabel.takeIf { kindHasUngrouped })).distinct()
        return (listOf(recentCategory, allLabel) + inside + standalone + ungroupedLabel).distinct()
    }
    val allCategories = ordered(visibleImportedCategories)
    val tabCategories = ordered(importedCategories)
    val activeInventoryBrush = (systemBrushes + usableImportedBrushes).firstOrNull { it.id == selectedBrushId }
    val activeGroup = activeInventoryBrush?.groupName?.ifBlank { ungroupedLabel } ?: requestedGroup
    // Preserve browsing unless the active brush was changed outside this library while closed.
    val revealActiveOnOpen = remember { usage.category == null ||
        (usage.lastViewedBrushId != null && usage.lastViewedBrushId != selectedBrushId) }
    var selectedCategory by remember {
        mutableStateOf(openGroup?.takeIf { it in tabCategories }
            ?: (if (revealActiveOnOpen) activeGroup?.takeIf { it in tabCategories } else null)
            ?: usage.category?.takeIf { it in tabCategories } ?: activeGroup?.takeIf { it in tabCategories } ?: tabCategories.firstOrNull() ?: systemCategories.first())
    }
    var pendingCategoryReveal by remember { mutableStateOf<String?>(null) }
    val categoryListState = rememberLazyListState(usage.categoryScroll.index.coerceAtLeast(0), usage.categoryScroll.offset.coerceAtLeast(0))
    var manageGroups by remember { mutableStateOf(false) }
    var menuBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    var moveBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    val gridLayout = settings.brushGridLayout
    var menuGroup by remember { mutableStateOf<String?>(null) }
    var renameGroup by remember { mutableStateOf<String?>(null) }
    var renameGroupValue by remember { mutableStateOf("") }
    var deleteGroup by remember { mutableStateOf<String?>(null) }
    var groupTabsShown by remember { mutableStateOf(groupTabs || kind != null) }
    // As the Sub Tool palette wherever the groups are tabs: the pop-up, and a narrow docked window.
    val columnLook = kinds != null && (kind != null || groupTabsShown)
    val groupDropBounds = remember { mutableMapOf<String, Rect>() }
    val brushDragBounds = remember { mutableMapOf<String, Rect>() }
    val categoryViewport = remember { arrayOf<Rect?>(null) }
    val presetViewport = remember { arrayOf<Rect?>(null) }
    var draggingBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    var draggingBrushIds by remember { mutableStateOf(emptySet<String>()) }
    var brushDragPosition by remember { mutableStateOf<Offset?>(null) }
    val liveBrushDragPoint by rememberUpdatedState(brushDragPosition)
    val edgeDensity = LocalDensity.current.density
    fun edgeVelocity(along: Float, start: Float, end: Float): Float {
        val edge = 36f * edgeDensity
        return when { along < start + edge -> -8f * edgeDensity; along > end - edge -> 8f * edgeDensity; else -> 0f }
    }
    // A lifted brush near the end of the category column, or of the tab strip, scrolls it.
    LaunchedEffect(draggingBrush?.id, groupTabsShown) {
        if (draggingBrush == null) return@LaunchedEffect
        while (true) {
            val point = liveBrushDragPoint
            val bounds = categoryViewport[0]
            val velocity = when {
                point == null || bounds == null -> 0f
                groupTabsShown && point.y in bounds.top..bounds.bottom -> edgeVelocity(point.x, bounds.left, bounds.right)
                !groupTabsShown && point.x in bounds.left..bounds.right -> edgeVelocity(point.y, bounds.top, bounds.bottom)
                else -> 0f
            }
            if (velocity != 0f) categoryListState.scrollBy(velocity)
            kotlinx.coroutines.delay(16)
        }
    }
    val hoveredBrushCategory = brushDragPosition?.let { point -> groupDropBounds.entries.firstOrNull { it.value.contains(point) }?.key }
    LaunchedEffect(draggingBrush?.id, hoveredBrushCategory) {
        if (draggingBrush == null || hoveredBrushCategory == null) return@LaunchedEffect
        kotlinx.coroutines.delay(550)
        selectedCategory = hoveredBrushCategory
        collapsedGroupPaths = collapsedGroupPaths - hoveredBrushCategory
    }
    var managingBrushes by remember { mutableStateOf(false) }
    var selectedBrushIds by remember { mutableStateOf(emptySet<String>()) }
    val currentSelectedBrushIds by rememberUpdatedState(selectedBrushIds)
    var batchGroupOperation by remember { mutableStateOf<BrushBatchGroupOperation?>(null) }
    var confirmBatchDelete by remember { mutableStateOf(false) }
    val brushManagementDescription = tr("Brush management: ${selectedBrushIds.size} selected", "笔刷管理：已选择 ${selectedBrushIds.size} 支")
    val brushListDescription = tr("Brush presets", "笔刷预设列表")
    val groupCopySuffix = tr("copy", "副本")
    @Composable fun categoryLabel(category: String): String = when (category) {
        recentCategory -> tr("Recent", "最近使用")
        "Pen" -> tr("Pen", "钢笔")
        "Pencil" -> tr("Pencil", "铅笔")
        "Crayon" -> tr("Crayon", "蜡笔")
        "Watercolor" -> tr("Watercolor", "水彩")
        "Brush" -> tr("Brush", "画笔")
        "Decoration" -> tr("Decoration", "装饰")
        "Effect" -> tr("Effect", "效果")
        "Hatching" -> tr("Hatching", "排线")
        "Pattern" -> tr("Pattern", "花纹")
        "Clothing" -> tr("Clothing", "服饰")
        "Plant" -> tr("Plant", "植物")
        "Landscape" -> tr("Landscape", "风景")
        "Blend" -> tr("Blend", "混色")
        "Liquify" -> tr("Liquify", "液化")
        SystemBrushCatalog.PAINT_BLEND_GROUP -> tr("Paint Blend", "颜料混合")
        "Airbrush" -> tr("Airbrush", "喷枪")
        "Erasers" -> tr("Erasers", "橡皮")
        else -> BrushGroupOperations.displayName(category).ifBlank { category }
    }
    fun finishBrushManagement() {
        managingBrushes = false
        selectedBrushIds = emptySet()
        draggingBrush = null
        draggingBrushIds = emptySet()
        brushDragPosition = null
    }
    fun applyBrushGroupOperation(ids: Set<String>, group: String, copy: Boolean) {
        onReplaceBrushes(BrushGroupDrop.into(brushes, systemBrushes, ids, group, copy, groupCopySuffix) { UUID.randomUUID().toString() })
        selectedCategory = BrushGroupOperations.normalize(group).ifBlank { ungroupedLabel }
        finishBrushManagement()
    }
    /** A brush dropped on a group: the user's brushes move there, factory brushes are copied (as in Procreate). */
    fun dropIntoGroup(ids: Set<String>, group: String) {
        val joining = BrushGroupDrop.joining(ids, group, systemBrushes + brushes)
        if (joining.isNotEmpty()) applyBrushGroupOperation(joining, group, copy = false) else finishBrushManagement()
    }
    @Composable
    fun Modifier.brushDropTarget(brush: ImportedBrush): Modifier {
        DisposableEffect(brush.id) {
            onDispose { brushDragBounds.remove(brush.id) }
        }
        return this.onGloballyPositioned { coordinates -> brushDragBounds[brush.id] = coordinates.boundsInWindow() }
    }

    fun brushDropHovered(brush: ImportedBrush): Boolean {
        val moving = draggingBrush ?: return false
        val point = brushDragPosition ?: return false
        return brush.id !in draggingBrushIds && moving.format != BrushFormat.SYSTEM &&
            BrushGroupOperations.normalize(moving.groupName).equals(BrushGroupOperations.normalize(brush.groupName), true) &&
            brushDragBounds[brush.id]?.contains(point) == true
    }

    fun finishBrushDrag() {
        val brush = draggingBrush ?: return
        val draggedIds = draggingBrushIds.ifEmpty { setOf(brush.id) }
        val point = brushDragPosition
        val category = point?.let { p -> groupDropBounds.entries.firstOrNull { it.value.contains(p) }?.key }
        val targetId = point?.let { p -> brushDragBounds.entries.firstOrNull { it.key !in draggedIds && it.value.contains(p) }?.key }
        val targetBrush = (systemBrushes + brushes).firstOrNull { it.id == targetId }
        if (category != null) dropIntoGroup(draggedIds, category)
        else if (targetBrush != null && !BrushGroupOperations.normalize(brush.groupName).equals(BrushGroupOperations.normalize(targetBrush.groupName), true)) {
            applyBrushGroupOperation(draggedIds, targetBrush.groupName, copy = false)
        } else if (targetId != null && draggedIds.size == 1 && brush.format != BrushFormat.SYSTEM) {
            val peers = BrushGroupOperations.orderForDisplay(brushes.filter {
                BrushGroupOperations.normalize(it.groupName).equals(BrushGroupOperations.normalize(brush.groupName), true)
            })
            val from = peers.indexOfFirst { it.id == brush.id }
            val to = peers.indexOfFirst { it.id == targetId }
            if (from >= 0 && to >= 0 && from != to) onReorderBrush(brush.id, to - from)
        }
        else if (point != null && presetViewport[0]?.contains(point) == true && selectedCategory in importedCategories && !BrushGroupOperations.normalize(brush.groupName).equals(selectedCategory, true)) {
            applyBrushGroupOperation(draggedIds, selectedCategory, copy = false)
        }
        draggingBrush = null
        draggingBrushIds = emptySet()
        brushDragPosition = null
    }
    fun reorderGroup(category: String, target: String) {
        val parent = BrushGroupOperations.parent(category)
        val siblings = importedCategories.filter { path -> BrushGroupOperations.parent(path)?.equals(parent, true) ?: (parent == null) }
        val from = siblings.indexOfFirst { it.equals(category, true) }
        val to = siblings.indexOfFirst { it.equals(target, true) }
        if (from >= 0 && to >= 0 && from != to) {
            onReplaceBrushes(BrushGroupOperations.moveGroup(brushes, category, to - from))
            onReplaceGroups(BrushGroupOperations.moveRegisteredGroup(registeredGroups, category, to - from))
        }
    }
    /** A group made or copied here stays with the tool it was made in, whatever its name suggests. */
    fun keepKind(path: String, wanted: BrushToolKind?) {
        if (kinds != null && wanted != null && BrushToolKinds.ofGroup(path, groupKinds) != wanted)
            kinds.onAssignments(BrushToolKinds.assign(groupKinds, path, wanted))
    }
    fun duplicateGroup(category: String) {
        val parent = BrushGroupOperations.parent(category)
        val base = "${BrushGroupOperations.displayName(category)} $groupCopySuffix"
        var candidate = listOfNotNull(parent, base).joinToString("/")
        var suffix = 2
        while (importedCategories.any { it.equals(candidate, true) }) {
            candidate = listOfNotNull(parent, "$base $suffix").joinToString("/")
            suffix++
        }
        val updated = BrushGroupOperations.duplicateGroup(brushes, category, candidate, groupCopySuffix)
        onReplaceBrushes(updated)
        onReplaceGroups(BrushGroupOperations.reconcileRegisteredGroups(registeredGroups + candidate, updated))
        keepKind(candidate, BrushToolKinds.ofGroup(category, groupKinds))
        selectedCategory = candidate
    }
    LaunchedEffect(tabCategories, pendingCategoryReveal) {
        if (pendingCategoryReveal == null && selectedCategory !in tabCategories) selectedCategory = tabCategories.first()
    }
    LaunchedEffect(importedCategories, pendingCategoryReveal) {
        val pending = pendingCategoryReveal ?: return@LaunchedEffect
        val created = importedCategories.firstOrNull { it.equals(pending, true) } ?: return@LaunchedEffect
        selectedCategory = created
        collapsedGroupPaths = collapsedGroupPaths - generateSequence(BrushGroupOperations.parent(created), BrushGroupOperations::parent).toSet()
        pendingCategoryReveal = null
    }
    var revealedCategory by remember { mutableStateOf(if (revealActiveOnOpen) null else selectedCategory) }
    val shownCategories = if (groupTabsShown) tabCategories else allCategories
    LaunchedEffect(selectedCategory, shownCategories) {
        if (revealedCategory != selectedCategory) {
            if (draggingBrush == null) shownCategories.indexOf(selectedCategory).takeIf { it >= 0 }?.let { categoryListState.animateScrollToItem(it) }
            revealedCategory = selectedCategory
        }
    }
    val usableLibraryBrushes = remember(systemBrushes, usableImportedBrushes) {
        BrushLibraryInventory.selectable(systemBrushes, usableImportedBrushes)
    }
    val visibleLibraryBrushes = remember(usableLibraryBrushes, kind, groupKinds) {
        BrushInPlaceEdit.inFactorySlots(usableLibraryBrushes).filter { !it.hidden && ofKind(it) }
    }
    val recentBrushIds = remember(visibleLibraryBrushes, usage) { usage.displayedIds(visibleLibraryBrushes.mapTo(linkedSetOf(), ImportedBrush::id)) }
    var brushSearchOpen by rememberSaveable { mutableStateOf(false) }
    var brushSearch by rememberSaveable { mutableStateOf("") }
    val displayed = remember(visibleLibraryBrushes, usage, selectedCategory, brushSearch) {
        val query = brushSearch.trim()
        if (query.isNotEmpty()) {
            visibleLibraryBrushes.filter { brush ->
                brush.name.contains(query, ignoreCase = true) ||
                    brush.groupName.contains(query, ignoreCase = true) ||
                    brush.format.label.contains(query, ignoreCase = true)
            }
        } else {
            val categoryBrushes = if (selectedCategory == recentCategory) {
                val byId = visibleLibraryBrushes.associateBy(ImportedBrush::id)
                recentBrushIds.mapNotNull(byId::get)
            } else visibleLibraryBrushes.filter { brush ->
                when (selectedCategory) {
                    allLabel -> true
                    ungroupedLabel -> brush.format != BrushFormat.SYSTEM && (kind == null || brush.groupName.isBlank())
                    else -> if (brush.format == BrushFormat.SYSTEM) brush.groupName == selectedCategory else BrushGroupOperations.isWithin(brush.groupName, selectedCategory)
                }
            }
            if (selectedCategory == recentCategory) categoryBrushes else {
                val byId = categoryBrushes.associateBy(ImportedBrush::id)
                usage.orderInCategory(selectedCategory, categoryBrushes.map(ImportedBrush::id)).mapNotNull(byId::get)
            }
        }
    }
    LaunchedEffect(brushes) {
        val availableIds = usableLibraryBrushes.mapTo(linkedSetOf(), ImportedBrush::id)
        selectedBrushIds = selectedBrushIds.intersect(availableIds)
        if (managingBrushes && selectedBrushIds.isEmpty()) managingBrushes = false
    }
    val brushLibraryContext = LocalContext.current
    val versionHistoryStore = remember(brushLibraryContext) { BrushVersionHistoryStore(brushLibraryContext) }
    var historyBrush by remember { mutableStateOf<ImportedBrush?>(null) }
    val brushSearchDescription = tr("Brush search field", "笔刷搜索框")
    val listKey = "list:$selectedCategory"
    val gridKey = "grid:$selectedCategory"
    val presetListState = remember(selectedCategory) {
        val saved = usage.scrollPositions[listKey]
        androidx.compose.foundation.lazy.LazyListState(saved?.index?.coerceAtLeast(0) ?: 0, saved?.offset?.coerceAtLeast(0) ?: 0)
    }
    val presetGridState = remember(selectedCategory) {
        val saved = usage.scrollPositions[gridKey]
        androidx.compose.foundation.lazy.grid.LazyGridState(saved?.index?.coerceAtLeast(0) ?: 0, saved?.offset?.coerceAtLeast(0) ?: 0)
    }
    val activeBrushIndex = displayed.indexOfFirst { it.id == selectedBrushId }
    if (gridLayout) RevealSelectedItem(presetGridState, Unit, selectedBrushId, activeBrushIndex, enabled = revealActiveOnOpen)
    else RevealSelectedItem(presetListState, Unit, selectedBrushId, activeBrushIndex, enabled = revealActiveOnOpen)
    LaunchedEffect(draggingBrush?.id, gridLayout, selectedCategory) {
        if (draggingBrush == null) return@LaunchedEffect
        while (true) {
            val point = liveBrushDragPoint
            val bounds = presetViewport[0]
            if (point != null && bounds != null && point.x in bounds.left..bounds.right) {
                val velocity = edgeVelocity(point.y, bounds.top, bounds.bottom)
                if (velocity != 0f) { if (gridLayout) presetGridState.scrollBy(velocity) else presetListState.scrollBy(velocity) }
            }
            kotlinx.coroutines.delay(16)
        }
    }
    val currentUsage by rememberUpdatedState(usage)
    val currentViewedBrush by rememberUpdatedState(selectedBrushId)
    val currentOnUsage by rememberUpdatedState(onUsage)
    DisposableEffect(selectedCategory, presetListState, presetGridState) {
        onDispose {
            currentOnUsage(currentUsage.copy(
                category = selectedCategory,
                lastViewedBrushId = currentViewedBrush,
                scrollPositions = currentUsage.scrollPositions + mapOf(
                    listKey to app.inkloom.settings.BrushLibraryScrollPosition(presetListState.firstVisibleItemIndex, presetListState.firstVisibleItemScrollOffset),
                    gridKey to app.inkloom.settings.BrushLibraryScrollPosition(presetGridState.firstVisibleItemIndex, presetGridState.firstVisibleItemScrollOffset),
                ),
                categoryScroll = app.inkloom.settings.BrushLibraryScrollPosition(categoryListState.firstVisibleItemIndex, categoryListState.firstVisibleItemScrollOffset),
            ))
        }
    }

    val currentBrush = usableLibraryBrushes.firstOrNull { it.id == selectedBrushId }
    val recentView = selectedCategory == recentCategory
    fun pinnedHere(brush: ImportedBrush): Boolean =
        brush.id in (if (recentView) usage.pinnedIds else usage.categoryPins[selectedCategory].orEmpty())
    fun togglePin(brush: ImportedBrush) = onUsage(if (recentView) {
        if (pinnedHere(brush)) usage.unpin(brush.id) else usage.pin(brush.id)
    } else usage.toggleCategoryPin(selectedCategory, brush.id))
    fun findAction(brush: ImportedBrush): (() -> Unit)? = if (!recentView) null else ({
        onBrushSelected(brush)
        selectedCategory = tabCategories.firstOrNull { it.equals(brush.groupName, true) } ?: ungroupedLabel
    })
    fun clearAction(brush: ImportedBrush): (() -> Unit)? = if (!recentView && brush.format == BrushFormat.SYSTEM) null else ({
        when {
            recentView -> onUsage(usage.clear(brush.id))
            BrushInPlaceEdit.isInPlaceRecord(brush) -> onResetBrush(brush)
            else -> onDeleteBrush(brush.id)
        }
    })
    /** A copy of [brush] in its own group, made the current brush so the settings beside the list edit it at once. */
    fun duplicate(brush: ImportedBrush) {
        val copyId = UUID.randomUUID().toString()
        val updated = BrushGroupDrop.into(brushes, systemBrushes, setOf(brush.id), brush.groupName, copy = true, groupCopySuffix) { copyId }
        onReplaceBrushes(updated)
        updated.firstOrNull { it.id == copyId }?.let(onBrushSelected)
    }
    val clearText = if (recentView) tr("Clear", "清除记录") else tr("Delete", "删除")
    val resetText = tr("Reset", "重置")
    val actionsLabel = tr("Brush actions", "笔刷操作")
    @Composable fun BrushItem(brush: ImportedBrush, grid: Boolean) {
        val selected = selectedBrushId == brush.id
        val marks = BrushRowMarks(selected = selected, batchSelected = brush.id in selectedBrushIds,
            highlighted = draggingBrush?.id == brush.id || brushDropHovered(brush), pinned = pinnedHere(brush))
        val description = tr("Brush preset ${brush.name}", "笔刷预设 ${brush.name}")
        val item = Modifier.semantics {
            contentDescription = description
            this.selected = selected
            if (!managingBrushes) onLongClick(actionsLabel) { menuBrush = brush; true }
        }.brushDropTarget(brush).clickable {
            if (managingBrushes) selectedBrushIds = if (brush.id in currentSelectedBrushIds) currentSelectedBrushIds - brush.id else currentSelectedBrushIds + brush.id
            else if (!selected) onBrushSelected(brush)
        }
        RecentBrushActions(enabled = !managingBrushes, pinned = marks.pinned, language = settings.language,
            onPin = { togglePin(brush) }, onFind = findAction(brush), onClear = clearAction(brush),
            clearText = if (recentView) null else if (BrushInPlaceEdit.isInPlaceRecord(brush)) resetText else clearText) {
            Box {
                if (grid) BrushGridCard(brush, marks, item)
                else if (columnLook) BrushStrokeRow(brush, marks, item)
                else BrushListRow(brush, brushSizeLabel(savedSize(brush)), marks, item)
                BrushRowMenu(expanded = menuBrush?.id == brush.id, onDismiss = { menuBrush = null }, pinned = marks.pinned,
                    onPin = { togglePin(brush) }, onFind = findAction(brush), onMove = { moveBrush = brush },
                    onExport = { onExportBrush(brush) }, clearText = if (BrushInPlaceEdit.isInPlaceRecord(brush) && !recentView) resetText else clearText,
                    onClear = clearAction(brush), onEdit = { onOpenStudio(brush) }, onDuplicate = { duplicate(brush) },
                    onRegister = registerMaterial?.let { register -> { register { library, hooks -> MaterialPayloads.registerBrush(library, hooks, brush, brush.name) } } },
                    onExportSut = { BrushSutExport.pending = brush }, onSubToolSettings = { SubToolSettingsState.brush = brush })
            }
        }
    }
    SubToolSettingsState.brush?.let { editing ->
        SubToolSettingsDialog(editing) { SubToolSettingsState.brush = null }
    }
    @Composable fun PresetList(listModifier: Modifier) {
        val viewport = listModifier.onGloballyPositioned { presetViewport[0] = it.boundsInWindow() }.semantics { contentDescription = brushListDescription }
        if (recentView && displayed.isEmpty()) Box(listModifier.padding(20.dp), contentAlignment = Alignment.Center) {
            Text(tr("No recent brushes", "没有最近使用的笔刷"), color = MutedInk, fontSize = 12.sp)
        } else if (gridLayout) LazyVerticalGrid(
            columns = GridCells.Adaptive(132.dp), state = presetGridState, modifier = viewport,
            contentPadding = PaddingValues(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(displayed, key = { it.id }) { brush -> BrushItem(brush, grid = true) }
        } else LazyColumn(state = presetListState, modifier = viewport) {
            items(displayed, key = { it.id }) { brush -> BrushItem(brush, grid = false) }
        }
    }
    @Composable fun GroupMenu(category: String) = BrushGroupMenu(
        expanded = menuGroup == category, onDismiss = { menuGroup = null },
        onRename = { renameGroup = category; renameGroupValue = category },
        onDuplicate = { duplicateGroup(category) },
        onDelete = { deleteGroup = category },
        kind = BrushToolKinds.ofGroup(category, groupKinds),
        onKind = kinds?.let { library -> { moved -> library.onAssignments(BrushToolKinds.assign(groupKinds, category, moved)) } },
    )
    @Composable fun entries(paths: List<String>): List<BrushCategoryEntry> = paths.map { category ->
        val system = category in systemCategories
        val custom = category in importedCategories && !system
        val label = categoryLabel(category)
        BrushCategoryEntry(
            path = category, label = label,
            description = if (custom) tr("Brush group $label", "笔刷分组 $label") else tr("Brush category $label", "笔刷类别 $label"),
            count = when (category) {
                recentCategory -> recentBrushIds.size
                allLabel -> usableLibraryBrushes.size
                ungroupedLabel -> usableImportedBrushes.size
                else -> systemBrushes.count { !it.hidden && it.groupName.equals(category, true) } +
                    usableImportedBrushes.count { BrushGroupOperations.isWithin(it.groupName, category) }
            },
            depth = BrushGroupOperations.depth(category), system = system, custom = custom,
            hasChildren = importedCategories.any { BrushGroupOperations.parent(it)?.equals(category, true) == true },
            collapsed = category in collapsedGroupPaths,
        )
    }
    val hover = BrushDropHover(dragging = draggingBrush != null, category = hoveredBrushCategory)
    val panelOrigin = remember { arrayOf(Offset.Zero) }
    Surface(
        modifier = modifier.onGloballyPositioned { panelOrigin[0] = it.localToWindow(Offset.Zero) }
            .brushLibraryDragSurface(
                hit = { local -> brushDragBounds.entries.firstOrNull { it.value.contains(panelOrigin[0] + local) }?.key },
                start = { id, local ->
                    draggingBrush = usableLibraryBrushes.firstOrNull { it.id == id }
                    draggingBrushIds = if (managingBrushes) (currentSelectedBrushIds + id) else setOf(id)
                    if (managingBrushes && id !in currentSelectedBrushIds) selectedBrushIds = currentSelectedBrushIds + id
                    brushDragPosition = panelOrigin[0] + local
                },
                move = { local -> brushDragPosition = panelOrigin[0] + local },
                finish = { finishBrushDrag() },
                cancel = { draggingBrush = null; draggingBrushIds = emptySet(); brushDragPosition = null },
                press = { id -> if (!managingBrushes) menuBrush = usableLibraryBrushes.firstOrNull { it.id == id } },
            ),
        shape = RoundedCornerShape(0.dp),
        color = Paper,
        contentColor = Ink,
    ) {
        Column {
            BrushLibraryHeader(
                searchOpen = brushSearchOpen,
                onSearch = { brushSearchOpen = !brushSearchOpen; if (!brushSearchOpen) brushSearch = "" },
                menu = BrushLibraryMenu(
                    gridLayout = gridLayout, onGridLayout = onBrushGridLayout,
                    historyEnabled = currentBrush != null && currentBrush.format != BrushFormat.SYSTEM,
                    onHistory = { currentBrush?.let { historyBrush = it } },
                    managing = managingBrushes, onManaging = { on -> if (on) managingBrushes = true else finishBrushManagement() },
                    onManageGroups = { manageGroups = true },
                    onNewBrush = {
                        val group = selectedCategory.takeIf { it in systemCategories || it in importedCategories }
                        val created = BrushPresetV5Import.createUserRecord(ImportedBrush(name = newBrushName, format = BrushFormat.INKLOOM, compatibility = Compatibility.COMPLETE, sizeBytes = 0L, report = listOf(createdInInkloom), groupName = group.orEmpty()))
                        onReplaceBrushes(brushes + created)
                        onOpenStudio(created)
                    },
                    onImportFiles = { onImportBrushes(selectedCategory.takeIf { it != allLabel && it != ungroupedLabel && it != recentCategory }) },
                    onImportFolder = onImportBrushFolder,
                    importIssues = brushImportFailureCount, onImportIssues = onOpenBrushImportFailures,
                ),
                action = headerAction,
            )
            HorizontalDivider(color = OutlineSoft)
            if (brushSearchOpen) {
                StudioOutlinedTextField(
                    value = brushSearch,
                    onValueChange = { brushSearch = it },
                    leadingIcon = { Icon(InkloomIcons.Search, null, Modifier.size(17.dp)) },
                    trailingIcon = { if (brushSearch.isNotEmpty()) IconButton(onClick = { brushSearch = "" }) { Icon(InkloomIcons.Close, null, Modifier.size(16.dp)) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                        .semantics { contentDescription = brushSearchDescription },
                )
                HorizontalDivider(color = OutlineSoft)
            }
            if (managingBrushes) BrushManagementBar(
                selected = selectedBrushIds.size, description = brushManagementDescription,
                canDelete = selectedBrushIds.any { id -> brushes.any { it.id == id } },
                onExit = ::finishBrushManagement, onAll = { selectedBrushIds = displayed.mapTo(linkedSetOf(), ImportedBrush::id) },
                onMove = { batchGroupOperation = BrushBatchGroupOperation.MOVE }, onCopy = { batchGroupOperation = BrushBatchGroupOperation.COPY },
                onDelete = { confirmBatchDelete = true },
            )
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val tabs = groupTabs || kind != null || maxWidth < BrushGroupTabsBelow
                SideEffect { groupTabsShown = tabs }
                if (tabs) Column(Modifier.fillMaxSize()) {
                    BrushGroupTabs(entries(tabCategories), selectedCategory, categoryListState, hover, groupDropBounds,
                        onViewport = { categoryViewport[0] = it }, onSelect = { selectedCategory = it },
                        groupMenu = { GroupMenu(it) }, onGroupMenu = { menuGroup = it },
                        icon = { path -> if (!columnLook || path == recentCategory || path == allLabel || path == ungroupedLabel) null else brushGroupIcon(path, groupKinds) },
                        onDropOnTool = kinds?.let { library -> { path, moved -> library.onAssignments(BrushToolKinds.assign(groupKinds, path, moved)) } })
                    HorizontalDivider(color = OutlineSoft)
                    PresetList(Modifier.weight(1f).fillMaxWidth())
                    if (columnLook && !managingBrushes) BrushColumnCommands(
                        onImport = { onImportBrushes(selectedCategory.takeIf { it != allLabel && it != ungroupedLabel && it != recentCategory }) },
                        onDuplicate = currentBrush?.let { brush -> { duplicate(brush) } },
                        onDelete = currentBrush?.let(::clearAction))
                } else BrushLibrarySplitLayout(settings.brushCategoryWidthDp, onBrushCategoryWidth,
                    tr("Resize brush categories", "调整笔刷分类栏宽度"), Modifier.fillMaxSize()) { categoryWidth, divider ->
                    BrushCategoryColumn(entries(allCategories), selectedCategory, categoryListState, categoryWidth, hover, groupDropBounds,
                        onViewport = { categoryViewport[0] = it }, onSelect = { selectedCategory = it },
                        onToggleCollapsed = { category ->
                            collapsedGroupPaths = if (category in collapsedGroupPaths) collapsedGroupPaths - category else collapsedGroupPaths + category
                        },
                        onReorderGroup = ::reorderGroup, groupMenu = { GroupMenu(it) }, onGroupMenu = { menuGroup = it })
                    divider()
                    PresetList(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        draggingBrush?.let { lifted ->
            val dragPreviewDescription = tr("Dragged brush preview", "拖动中的笔刷预览")
            val dragLabel = if (draggingBrushIds.size > 1) tr("${draggingBrushIds.size} brushes", "${draggingBrushIds.size} 支笔刷") else lifted.name
            Text(dragLabel, color = Ink, maxLines = 1, fontSize = 12.sp,
                modifier = Modifier.offset {
                    val point = (brushDragPosition ?: panelOrigin[0]) - panelOrigin[0]
                    IntOffset(point.x.roundToInt() + 20, point.y.roundToInt() - 48)
                }.wrapContentSize(Alignment.TopStart, unbounded = true).widthIn(max = 220.dp).heightIn(max = 40.dp)
                    .semantics { contentDescription = dragPreviewDescription }.shadow(8.dp, RoundedCornerShape(8.dp))
                    .background(SageContainer, RoundedCornerShape(8.dp)).padding(12.dp, 8.dp))
        }
    }
    batchGroupOperation?.let { operation ->
        BrushBatchGroupDialog(
            count = selectedBrushIds.size,
            groups = importedCategories,
            operation = operation,
            onDismiss = { batchGroupOperation = null },
            onApply = { group ->
                applyBrushGroupOperation(selectedBrushIds, group, copy = operation == BrushBatchGroupOperation.COPY)
                batchGroupOperation = null
            },
        )
    }
    if (confirmBatchDelete) StudioDialog(
        onDismissRequest = { confirmBatchDelete = false },
        title = { Text(tr("Delete selected brushes?", "删除所选笔刷？")) },
        text = { Text(tr("System brushes are kept.", "系统笔刷会保留。")) },
        confirmButton = { Button(onClick = {
            onReplaceBrushes(brushes.filterNot { it.id in selectedBrushIds })
            confirmBatchDelete = false
            finishBrushManagement()
        }) { Text(tr("Delete", "删除")) } },
        dismissButton = { TextButton(onClick = { confirmBatchDelete = false }) { Text(tr("Cancel", "取消")) } },
    )
    moveBrush?.let { brush ->
        BrushMoveToGroupDialog(
            brush = brush,
            groups = importedCategories,
            onDismiss = { moveBrush = null },
            onMove = { group ->
                applyBrushGroupOperation(setOf(brush.id), group, copy = false)
                moveBrush = null
            },
        )
    }
    renameGroup?.let { oldName ->
        BrushGroupRenameDialog(renameGroupValue, { renameGroupValue = it }, onDismiss = { renameGroup = null }, onRename = {
            val updated = BrushGroupOperations.rename(brushes, oldName, renameGroupValue)
            onReplaceBrushes(updated)
            onReplaceGroups(BrushGroupOperations.reconcileRegisteredGroups(BrushGroupOperations.renameRegisteredGroups(registeredGroups, oldName, renameGroupValue), updated))
            kinds?.onAssignments?.invoke(BrushToolKinds.renamed(groupKinds, oldName, renameGroupValue))
            selectedCategory = BrushGroupOperations.normalize(renameGroupValue).takeIf(String::isNotBlank) ?: allLabel
            renameGroup = null
        })
    }
    deleteGroup?.let { group ->
        BrushGroupDeleteDialog(brushes.count { BrushGroupOperations.isWithin(it.groupName, group) }, onDismiss = { deleteGroup = null }, onDelete = {
            val updated = BrushGroupOperations.deleteGroup(brushes, group)
            onReplaceBrushes(updated)
            onReplaceGroups(BrushGroupOperations.reconcileRegisteredGroups(BrushGroupOperations.deleteRegisteredGroup(registeredGroups, group), updated))
            kinds?.onAssignments?.invoke(BrushToolKinds.deleted(groupKinds, group))
            selectedCategory = allLabel
            deleteGroup = null
        })
    }
    historyBrush?.let { brush ->
        var versions by remember(brush.id) { mutableStateOf(versionHistoryStore.versions(brush.id)) }
        BrushVersionHistoryDialog(
            brush = brush,
            versions = versions,
            onDismiss = { historyBrush = null },
            onRestore = { version ->
                versionHistoryStore.record(brush)
                val restored = versionHistoryStore.restore(brush, version)
                onUpdateBrush(restored)
                historyBrush = restored
                versions = versionHistoryStore.versions(brush.id)
            },
            onDelete = { version ->
                versionHistoryStore.delete(version.versionId)
                versions = versionHistoryStore.versions(brush.id)
            },
        )
    }
    if (manageGroups) BrushGroupManagerDialog(
        groups = manageableCategories,
        initialParent = selectedCategory.takeIf { category -> category in systemCategories || category in importedCategories },
        onDismiss = { manageGroups = false },
        onRename = { oldName, newName ->
            val updated = BrushGroupOperations.rename(brushes, oldName, newName)
            onReplaceBrushes(updated)
            onReplaceGroups(BrushGroupOperations.reconcileRegisteredGroups(BrushGroupOperations.renameRegisteredGroups(registeredGroups, oldName, newName), updated))
        },
        onMove = { group, delta ->
            onReplaceBrushes(BrushGroupOperations.moveGroup(brushes, group, delta))
            onReplaceGroups(BrushGroupOperations.moveRegisteredGroup(registeredGroups, group, delta))
        },
        onCreate = { path ->
            val normalized = BrushGroupOperations.normalize(path)
            if (normalized.isNotBlank()) {
                pendingCategoryReveal = normalized
                selectedCategory = normalized
                collapsedGroupPaths = collapsedGroupPaths - generateSequence(BrushGroupOperations.parent(normalized), BrushGroupOperations::parent).toSet()
                onReplaceGroups(BrushGroupOperations.reconcileRegisteredGroups(registeredGroups + normalized, brushes))
                keepKind(normalized, kind)
            }
        },
    )
}

@Composable
internal fun BrushTipPreview(brush: ImportedBrush, modifier: Modifier = Modifier) {
    BrushStrokePreview(brush, LocalUiLanguage.current, modifier)
}

@Composable
internal fun BrushSettingSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) {
    val name = localizedBrushLabel(label)
    val description = tr("$name slider", "$name 滑块")
    Column { Row { Text(name, Modifier.weight(1f), fontSize = 12.sp); Text(if (range.endInclusive > 10f) "%.1f".format(value) else "%.2f".format(value), color = MutedInk, fontSize = 11.sp) }; BrushParameterSlider(value, onValue, valueRange = range, modifier = Modifier.semantics { contentDescription = description }) }
}
