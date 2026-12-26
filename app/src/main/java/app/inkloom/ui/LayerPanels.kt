package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import app.inkloom.document.LayerDrop
import app.inkloom.document.LayerDropPosition
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.*
import app.inkloom.model.*
import app.inkloom.settings.AppSettings
import app.inkloom.settings.LayerRowDensity
import app.inkloom.settings.text
import app.inkloom.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LayerMaskMenuItems(
    layer: InkLayer,
    transferTargets: List<InkLayer> = emptyList(),
    onTransfer: (targetLayerId: String, copy: Boolean) -> Unit = { _, _ -> },
    onExpression: () -> Unit = {},
    onCommand: (LayerMaskCommand) -> Unit,
) {
    if (layer.role == LayerRole.BACKGROUND) return
    val mask = layer.mask
    if (mask == null) {
        StudioMenuItem(
            text = { Text(tr("Mask selection", "蒙版选区")) },
            leadingIcon = { Icon(InkloomIcons.Filter, null) },
            onClick = { onCommand(LayerMaskCommand.CREATE_MASK_SELECTION) },
        )
        StudioMenuItem(
            text = { Text(tr("Mask outside selection", "蒙版选区外")) },
            leadingIcon = { Icon(InkloomIcons.FilterOff, null) },
            onClick = { onCommand(LayerMaskCommand.CREATE_MASK_OUTSIDE_SELECTION) },
        )
    } else {
        StudioMenuItem(
            text = { Text(tr("Edit layer mask", "编辑图层蒙版")) },
            leadingIcon = { Icon(InkloomIcons.Brush, null) },
            onClick = { onCommand(LayerMaskCommand.EDIT) },
        )
        StudioMenuItem(text = { Text(tr("Reveal all", "全部显示")) }, onClick = { onCommand(LayerMaskCommand.FILL_WHITE) })
        StudioMenuItem(text = { Text(tr("Hide all", "全部隐藏")) }, onClick = { onCommand(LayerMaskCommand.FILL_BLACK) })
        StudioMenuItem(text = { Text(tr("Hide current selection", "隐藏当前选区")) }, onClick = { onCommand(LayerMaskCommand.HIDE_SELECTION) })
        StudioMenuItem(text = { Text(tr("Reveal current selection", "显示当前选区")) }, onClick = { onCommand(LayerMaskCommand.REVEAL_SELECTION) })
        StudioMenuItem(
            text = { Text(if (mask.enabled) tr("Disable layer mask", "停用图层蒙版") else tr("Enable layer mask", "启用图层蒙版")) },
            onClick = { onCommand(LayerMaskCommand.TOGGLE_ENABLED) },
        )
        StudioMenuItem(
            text = { Text(if (mask.linked) tr("Unlink mask from layer", "解除蒙版与图层链接") else tr("Link mask to layer", "链接蒙版与图层")) },
            leadingIcon = { Icon(if (mask.linked) InkloomIcons.LinkOff else InkloomIcons.Link, null) },
            onClick = { onCommand(LayerMaskCommand.TOGGLE_LINKED) },
        )
        StudioMenuItem(
            text = { Text(tr("Show or hide mask overlay", "显示或隐藏蒙版覆盖")) },
            onClick = { onCommand(LayerMaskCommand.TOGGLE_OVERLAY) },
        )
        StudioMenuItem(
            text = { Text(tr("Mask gradients and threshold", "蒙版渐变与阈值")) },
            onClick = onExpression,
        )
        StudioMenuItem(text = { Text(tr("Invert layer mask", "反相图层蒙版")) }, onClick = { onCommand(LayerMaskCommand.INVERT) })
        if (mask.surface != null) StudioMenuItem(
            text = { Text(tr("Load mask as selection", "从蒙版载入选区")) },
            onClick = { onCommand(LayerMaskCommand.LOAD_AS_SELECTION) },
        )
        if (layer.role != LayerRole.ADJUSTMENT) StudioMenuItem(
            text = { Text(tr("Apply layer mask", "应用图层蒙版")) },
            onClick = { onCommand(LayerMaskCommand.APPLY) },
        )
        transferTargets.forEach { target ->
            StudioMenuItem(
                text = { Text("${tr("Copy mask to", "复制蒙版到")} ${target.name}") },
                onClick = { onTransfer(target.id, true) },
            )
            StudioMenuItem(
                text = { Text("${tr("Move mask to", "移动蒙版到")} ${target.name}") },
                onClick = { onTransfer(target.id, false) },
            )
        }
        StudioMenuItem(text = { Text(tr("Delete layer mask", "删除图层蒙版")) }, onClick = { onCommand(LayerMaskCommand.DELETE) })
    }
}

@Composable
private fun LayerMaskThumbnailView(mask: LayerMask, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val snapshot by produceState<app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot?>(null, mask.surface) {
        value = mask.surface?.let { reference ->
            withContext(Dispatchers.IO) { runCatching { DocumentAssetService(context).loadMaskTileSurface(reference).snapshot() }.getOrNull() }
        }
    }
    val expressed = remember(snapshot, mask.showGradients, mask.expressionThreshold) {
        snapshot?.let(mask::expressed)
    }
    if (snapshot == null) {
        Icon(InkloomIcons.Filter, tr("Layer mask", "图层蒙版"), modifier, tint = if (mask.enabled) Ink else MutedInk)
        return
    }
    Canvas(
        modifier
            .clip(RoundedCornerShape(2.dp))
            .background(SageContainer)
            .border(1.dp, OutlineSoft, RoundedCornerShape(2.dp)),
    ) {
        drawIntoCanvas { composeCanvas ->
            app.inkloom.engine.v5.android.MaskTileCanvasRenderer.draw(
                requireNotNull(expressed),
                composeCanvas.nativeCanvas,
                android.graphics.RectF(0f, 0f, size.width, size.height),
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = if (mask.enabled) 255 else 96
                },
            )
        }
    }
}

internal fun layerPaletteColor(color: LayerPaletteColor): Color = when (color) {
    LayerPaletteColor.NONE -> Color.Transparent
    LayerPaletteColor.GRAY -> Color(0xFF858585)
    LayerPaletteColor.RED -> Color(0xFFB95B5B)
    LayerPaletteColor.ORANGE -> Color(0xFFC17A42)
    LayerPaletteColor.YELLOW -> Color(0xFFD9BE5C)
    LayerPaletteColor.GREEN -> Color(0xFF5F956C)
    LayerPaletteColor.BLUE -> Color(0xFF627FA6)
    LayerPaletteColor.VIOLET -> Color(0xFF8A6D9E)
}

@Composable
internal fun layerPaletteColorName(color: LayerPaletteColor): String = when (color) {
    LayerPaletteColor.NONE -> tr("None", "无")
    LayerPaletteColor.GRAY -> tr("Gray", "灰色")
    LayerPaletteColor.RED -> tr("Red", "红色")
    LayerPaletteColor.ORANGE -> tr("Orange", "橙色")
    LayerPaletteColor.YELLOW -> tr("Yellow", "黄色")
    LayerPaletteColor.GREEN -> tr("Green", "绿色")
    LayerPaletteColor.BLUE -> tr("Blue", "蓝色")
    LayerPaletteColor.VIOLET -> tr("Violet", "紫色")
}

@Composable
internal fun LayerPanel(
    page: InkPage,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    activeLayerId: String,
    brushColor: Int,
    secondaryBrushColor: Int,
    onClose: () -> Unit,
    onColor: (Int) -> Unit,
    onSelect: (String) -> Unit,
    onSelectContents: (String, app.inkloom.engine.v5.surface.MaskComposeMode) -> Unit,
    hasSelection: Boolean,
    onAdd: () -> Unit,
    onAddFolder: () -> Unit,
    onAddAdjustment: (LayerAdjustmentKind) -> Unit,
    onEditAdjustment: (String) -> Unit,
    onAddGenerated: (GeneratedLayerKind) -> Unit = {},
    onEditGenerated: (String) -> Unit = {},
    onAddVector: () -> Unit = {},
    onEditVector: (String) -> Unit = {},
    onRulerAction: (String, LayerRulerAction) -> Unit = { _, _ -> },
    onFrameAction: (String?, FrameAction) -> Unit = { _, _ -> },
    onAddFigure: () -> Unit = {},
    onAddAnimation: () -> Unit = {},
    onAnimationTimeline: (String) -> Unit = {},
    onRasterize: (String) -> Unit = {},
    onConvertLayer: (String) -> Unit = {},
    onLineTone: (String) -> Unit = {},
    onConvertToVector: (String) -> Unit = {},
    onConvertToFileObject: (String) -> Unit = {},
    onLayerComps: () -> Unit = {},
    onRename: (String, String) -> Unit,
    onVisibility: (String) -> Unit,
    onSolo: (String) -> Unit,
    layerPickMode: Boolean, onLayerPickMode: (Boolean) -> Unit,
    onLock: (String) -> Unit,
    onOpacity: (String, LayerOpacityAction) -> Unit,
    onBlendMode: (String, LayerBlendMode) -> Unit,
    onThrough: (String) -> Unit,
    onPaletteColor: (String, LayerPaletteColor) -> Unit,
    onPaletteDisplay: (String, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onLayerColor: (String, app.inkloom.document.LayerColorReplacement?) -> Unit,
    onLayerEffects: (String, app.inkloom.document.LayerPropertyEffects) -> Unit = { _, _ -> },
    onToggleAlphaLock: (String) -> Unit,
    onToggleClippedToBelow: (String) -> Unit,
    onToggleReference: (String) -> Unit,
    onToggleDraft: (String) -> Unit,
    onToggleDrawingAssist: (String) -> Unit,
    onMaskCommand: (String, LayerMaskCommand) -> Unit,
    onMaskExpression: (String, Boolean, Int) -> Unit,
    onMaskTransfer: (String, String, Boolean) -> Unit,
    editingMaskId: String? = null,
    onRelocate: (String, Set<String>, LayerDrop) -> Unit,
    secondarySelection: Set<String>,
    onSecondarySelection: (Set<String>) -> Unit,
    onToggleFolderCollapsed: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onMergeDown: (String) -> Unit,
    onMerge: (RasterLayerMergeRequest) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteSelected: (String, Set<String>) -> Unit,
    onGroupSelected: (String, Set<String>) -> Unit,
    onUngroup: (String) -> Unit,
    onClear: (String) -> Unit = {},
    modifier: Modifier = Modifier.width(240.dp).fillMaxHeight().background(Paper).border(1.dp, OutlineSoft).padding(2.dp),
    onBulkLayers: (LayerBulkAction) -> Unit = {},
) {

    PaintingLayerPanel(
            page = page,
            settings = settings,
            onSettingsChange = onSettingsChange,
            activeLayerId = activeLayerId,
            brushColor = brushColor,
            secondaryBrushColor = secondaryBrushColor,
            onClose = onClose,
            onSelect = onSelect,
            onSelectContents = onSelectContents,
            hasSelection = hasSelection,
            onAdd = onAdd,
            onAddFolder = onAddFolder,
            onAddAdjustment = onAddAdjustment,
            onEditAdjustment = onEditAdjustment,
            onAddGenerated = onAddGenerated,
            onEditGenerated = onEditGenerated,
            onAddVector = onAddVector,
            onEditVector = onEditVector,
            onRulerAction = onRulerAction,
            onFrameAction = onFrameAction,
            onAddFigure = onAddFigure,
            onAddAnimation = onAddAnimation,
            onAnimationTimeline = onAnimationTimeline,
            onRasterize = onRasterize,
            onConvertLayer = onConvertLayer,
            onLineTone = onLineTone,
            onConvertToVector = onConvertToVector,
            onConvertToFileObject = onConvertToFileObject,
            onLayerComps = onLayerComps,
            onRename = onRename,
            onVisibility = onVisibility,
            onSolo = onSolo,
            layerPickMode = layerPickMode, onLayerPickMode = onLayerPickMode,
            onLock = onLock,
            onOpacity = onOpacity,
            onBlendMode = onBlendMode,
            onThrough = onThrough,
            onPaletteColor = onPaletteColor,
            onPaletteDisplay = onPaletteDisplay,
            onLayerColor = onLayerColor,
            onLayerEffects = onLayerEffects,
            onToggleAlphaLock = onToggleAlphaLock,
            onToggleClippedToBelow = onToggleClippedToBelow,
            onToggleReference = onToggleReference,
            onToggleDraft = onToggleDraft,
            onToggleDrawingAssist = onToggleDrawingAssist,
            onMaskCommand = onMaskCommand, onMaskExpression = onMaskExpression,
            onMaskTransfer = onMaskTransfer, editingMaskId = editingMaskId,
            onRelocate = onRelocate, secondarySelection = secondarySelection, onSecondarySelection = onSecondarySelection,
            onToggleFolderCollapsed = onToggleFolderCollapsed,
            onDuplicate = onDuplicate,
            onMergeDown = onMergeDown,
            onClear = onClear,
            onMerge = onMerge,
            onDelete = onDelete,
            onDeleteSelected = onDeleteSelected,
            onGroupSelected = onGroupSelected,
            onUngroup = onUngroup,
            modifier = modifier,
            onBulkLayers = onBulkLayers,
        )
}

@Composable
private fun LayerContentPreview(page: InkPage, layer: InkLayer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val assets = remember(context) { DocumentAssetService(context.applicationContext) }
    // The isolated thumbnail ignores compositing properties. An opacity drag must not decode
    // and redraw the entire layer on the IO pool for every intermediate value.
    val thumbnailLayer = layer.copy(opacity = 1f, visible = true, parentId = null,
        blendMode = LayerBlendMode.NORMAL, clippedToBelow = false)
    val toContent = LocalCanvasPreferences.current.layerThumbnails.toContent
    val thumbnail by produceState<android.graphics.Bitmap?>(null, page.id, page.crop, page.width, page.height,
        page.backgroundRotationQuarterTurns, thumbnailLayer,
        page.elements.filter { it.layerId == layer.id }, toContent) {
        value = PagePreviews.draw { runCatching { assets.renderLayerThumbnail(page, layer.id, toContent = toContent) }.getOrNull() }
    }
    Box(modifier.layerPictureGround(), contentAlignment = Alignment.Center) {
        thumbnail?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(3.dp), contentScale = ContentScale.Fit) }
    }
}

@Composable
private fun PaintingLayerPanel(
    page: InkPage,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    activeLayerId: String,
    brushColor: Int,
    secondaryBrushColor: Int,
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
    onSelectContents: (String, app.inkloom.engine.v5.surface.MaskComposeMode) -> Unit,
    hasSelection: Boolean,
    onAdd: () -> Unit,
    onAddFolder: () -> Unit,
    onAddAdjustment: (LayerAdjustmentKind) -> Unit,
    onEditAdjustment: (String) -> Unit,
    onAddGenerated: (GeneratedLayerKind) -> Unit = {},
    onEditGenerated: (String) -> Unit = {},
    onAddVector: () -> Unit = {},
    onEditVector: (String) -> Unit = {},
    onRulerAction: (String, LayerRulerAction) -> Unit = { _, _ -> },
    onFrameAction: (String?, FrameAction) -> Unit = { _, _ -> },
    onAddFigure: () -> Unit = {},
    onAddAnimation: () -> Unit = {},
    onAnimationTimeline: (String) -> Unit = {},
    onRasterize: (String) -> Unit = {},
    onConvertLayer: (String) -> Unit = {},
    onLineTone: (String) -> Unit = {},
    onConvertToVector: (String) -> Unit = {},
    onConvertToFileObject: (String) -> Unit = {},
    onLayerComps: () -> Unit = {},
    onRename: (String, String) -> Unit,
    onVisibility: (String) -> Unit,
    onSolo: (String) -> Unit,
    layerPickMode: Boolean, onLayerPickMode: (Boolean) -> Unit,
    onLock: (String) -> Unit,
    onOpacity: (String, LayerOpacityAction) -> Unit,
    onBlendMode: (String, LayerBlendMode) -> Unit,
    onThrough: (String) -> Unit,
    onPaletteColor: (String, LayerPaletteColor) -> Unit,
    onPaletteDisplay: (String, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onLayerColor: (String, app.inkloom.document.LayerColorReplacement?) -> Unit,
    onLayerEffects: (String, app.inkloom.document.LayerPropertyEffects) -> Unit = { _, _ -> },
    onToggleAlphaLock: (String) -> Unit,
    onToggleClippedToBelow: (String) -> Unit,
    onToggleReference: (String) -> Unit,
    onToggleDraft: (String) -> Unit,
    onToggleDrawingAssist: (String) -> Unit,
    onMaskCommand: (String, LayerMaskCommand) -> Unit,
    onMaskExpression: (String, Boolean, Int) -> Unit,
    onMaskTransfer: (String, String, Boolean) -> Unit,
    editingMaskId: String? = null,
    onRelocate: (String, Set<String>, LayerDrop) -> Unit,
    secondarySelection: Set<String>,
    onSecondarySelection: (Set<String>) -> Unit,
    onToggleFolderCollapsed: (String) -> Unit,
    onDuplicate: (String) -> Unit,
    onMergeDown: (String) -> Unit,
    onMerge: (RasterLayerMergeRequest) -> Unit,
    onDelete: (String) -> Unit,
    onDeleteSelected: (String, Set<String>) -> Unit,
    onGroupSelected: (String, Set<String>) -> Unit,
    onUngroup: (String) -> Unit,
    onClear: (String) -> Unit,
    modifier: Modifier,
    onBulkLayers: (LayerBulkAction) -> Unit = {},
) {
    var inlineRename by remember { mutableStateOf<String?>(null) }
    var effectsLayer by remember { mutableStateOf<InkLayer?>(null) }
    var expressionLayer by remember { mutableStateOf<InkLayer?>(null) }
    var expressionGradients by remember { mutableStateOf(true) }
    var expressionThreshold by remember { mutableFloatStateOf(128f) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var layerSearch by remember { mutableStateOf(app.inkloom.document.LayerSearch()) }
    val selectedLayerIds = secondarySelection
    val primaryListState = rememberLazyListState()
    val secondaryListState = rememberLazyListState()
    LaunchedEffect(page.id, activeLayerId) {
        page.layers.firstOrNull { it.id == activeLayerId }?.let { active ->
            LayerHierarchy.ancestors(page.layers, active).filter(InkLayer::collapsed).forEach { onToggleFolderCollapsed(it.id) }
        }
    }
    val primaryDrag = rememberLayerPanelDrag(page, activeLayerId, selectedLayerIds, primaryListState,
        with(LocalDensity.current) { 48.dp.toPx() },
        { onSecondarySelection(emptySet()); onSelect(it) }, onRelocate, onToggleFolderCollapsed)
    val secondaryDrag = rememberLayerPanelDrag(page, activeLayerId, selectedLayerIds, secondaryListState,
        with(LocalDensity.current) { 48.dp.toPx() },
        { onSecondarySelection(emptySet()); onSelect(it) }, onRelocate, onToggleFolderCollapsed)
    fun moveInto(layer: InkLayer, folder: InkLayer?) {
        val destination = folder?.let { LayerDrop(it.id, LayerDropPosition.INSIDE) }
            ?: layer.parentId?.let { LayerDrop(it, LayerDropPosition.ABOVE) } ?: return
        onRelocate(layer.id, setOf(layer.id), destination)
    }
    fun siblingDrop(layer: InkLayer, delta: Int): LayerDrop? {
        val siblings = page.layers.filter { it.parentId == layer.parentId }
        val target = siblings.getOrNull(siblings.indexOfFirst { it.id == layer.id } + delta) ?: return null
        if (target.role == LayerRole.BACKGROUND) return null
        return LayerDrop(target.id, if (delta > 0) LayerDropPosition.ABOVE else LayerDropPosition.BELOW)
    }
    val layerListDescription = tr("Layer list", "图层列表")
    val secondaryLayerListDescription = tr("Second layer list", "第二图层列表")
    val resizeLayerListsDescription = tr("Resize layer lists", "调整双图层列表高度")
    Surface(modifier, shape = RoundedCornerShape(0.dp), color = Paper, contentColor = Ink) {
        Column {
            val propertyLayer = page.layers.firstOrNull { it.id == activeLayerId }
            if (settings.layerShowProperties) LayerPropertiesBar(propertyLayer,
                editable = propertyLayer != null && propertyLayer.role != LayerRole.BACKGROUND &&
                    !LayerHierarchy.effectiveLocked(page.layers, propertyLayer),
                language = LocalUiLanguage.current,
                onOpacity = { onOpacity(activeLayerId, it) },
                onMode = { onBlendMode(activeLayerId, it) }, onThrough = { onThrough(activeLayerId) },
                toggles = LayerPropertyToggles(onClip = { onToggleClippedToBelow(activeLayerId) },
                    onReference = { onToggleReference(activeLayerId) }, onDraft = { onToggleDraft(activeLayerId) },
                    onLock = { onLock(activeLayerId) }, onAlphaLock = { onToggleAlphaLock(activeLayerId) },
                    onLayerColor = { propertyLayer?.let { onLayerColor(it.id, if (it.colorReplacement != null) null else DEFAULT_LAYER_COLOR) } },
                    onEffects = { effects -> propertyLayer?.let { if (effects != it.propertyEffects) onLayerEffects(it.id, effects) } }))
            // One compact command row (Layer command bar); "…" holds the rest, and stays when the row is hidden.
            val commands: @Composable (Boolean) -> Unit = { shown -> LayerCommandRow(propertyLayer, page.layers, settings, onSettingsChange, LayerCommands(
                onAdd = onAdd, onFolder = onAddFolder, onAdjustment = onAddAdjustment, onGenerated = onAddGenerated, onVector = onAddVector,
                onFrameFolder = { onFrameAction(null, FrameAction.CREATE) }, onFigure = onAddFigure, onAnimation = onAddAnimation,
                onAlphaLock = { onToggleAlphaLock(activeLayerId) },
                onReference = { onToggleReference(activeLayerId) }, onDraft = { onToggleDraft(activeLayerId) }, onMask = { onMaskCommand(activeLayerId, it) },
                onDuplicate = { onDuplicate(activeLayerId) }, onMergeDown = { onMergeDown(activeLayerId) }, onDelete = { onDelete(activeLayerId) },
                onMerge = { operation -> onMerge(RasterLayerMergeRequest(operation, activeLayerId, selectedLayerIds + activeLayerId)) },
                canMergeSelected = selectedLayerIds.isNotEmpty(), onBulk = onBulkLayers, onLayerComps = onLayerComps,
                layerPickMode = layerPickMode, onLayerPickMode = onLayerPickMode,
                searchOpen = searchOpen, onSearch = { searchOpen = !searchOpen; if (!searchOpen) layerSearch = app.inkloom.document.LayerSearch() },
            ), commandsShown = shown) }
            if (!settings.layerShowCommands || !settings.layerCommandsAtBottom) commands(settings.layerShowCommands)

            HorizontalDivider(color = OutlineSoft)
            if (searchOpen) LayerSearchBar(layerSearch, { layerSearch = it })
            if (selectedLayerIds.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().height(38.dp).background(Paper).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${selectedLayerIds.size} ${tr("selected", "项已选")}", Modifier.weight(1f), fontSize = 10.sp)
                    IconButton({ selectedLayerIds.forEach(onVisibility) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Eye, tr("Toggle selected layer visibility", "切换所选图层可见性"), Modifier.size(17.dp)) }
                    IconButton({ selectedLayerIds.forEach(onLock) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Lock, tr("Toggle selected layer lock", "切换所选图层锁定"), Modifier.size(17.dp)) }
                    IconButton({ onGroupSelected(activeLayerId, selectedLayerIds + activeLayerId); onSecondarySelection(emptySet()) }, Modifier.size(32.dp)) {
                        Icon(InkloomIcons.FolderAdd, tr("Group selected layers", "将所选图层编组"), Modifier.size(17.dp))
                    }
                    IconButton({
                        onMerge(RasterLayerMergeRequest(RasterLayerMergeOperation.MERGE_SELECTED, activeLayerId, selectedLayerIds + activeLayerId))
                        onSecondarySelection(emptySet())
                    }, Modifier.size(32.dp)) { Icon(InkloomIcons.Merge, tr("Merge selected layers", "合并所选图层"), Modifier.size(17.dp)) }
                    IconButton({ selectedLayerIds.mapNotNull { id -> page.layers.firstOrNull { it.id == id } }.filter(app.inkloom.document.LayerDeletion::allowed).map { it.id }.toSet().takeIf { it.isNotEmpty() }?.let { ids -> onDeleteSelected(ids.first(), ids) }; onSecondarySelection(emptySet()) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Trash, tr("Delete selected custom layers", "删除所选自定义图层"), Modifier.size(17.dp)) }
                    IconButton({ onSecondarySelection(emptySet()) }, Modifier.size(32.dp)) { Icon(InkloomIcons.Close, tr("Exit layer selection", "退出图层多选"), Modifier.size(17.dp)) }
                }
            }
            // A compact column needs room for the name: a lower row, a smaller thumbnail, no checkbox
            // column (a swipe still adds a layer to the selection) and a narrower menu button.
            val metrics = panelMetrics
            val rowHeight = when (settings.layerRowDensity) {
                LayerRowDensity.COMPACT -> 46.dp
                LayerRowDensity.COMFORTABLE -> 62.dp
                LayerRowDensity.LARGE -> 76.dp
            }.let { height -> metrics.layerRowLimit?.let { minOf(height, it) } ?: height }
            val thumbnailSize = when (settings.layerRowDensity) {
                LayerRowDensity.COMPACT -> 30.dp
                LayerRowDensity.COMFORTABLE -> 42.dp
                LayerRowDensity.LARGE -> 54.dp
            }.let { size -> metrics.layerThumbnailLimit?.let { minOf(size, it) } ?: size }
            val renderLayerList: @Composable (Modifier, androidx.compose.foundation.lazy.LazyListState, LayerPanelDrag, String) -> Unit = { listModifier, listState, drag, description ->
            // A search looks inside collapsed folders too.
            val filteredLayers = layerSearch.rows(page.layers, LayerHierarchy.panelOrder(page.layers.map {
                if (it.id in drag.expanded || layerSearch.isActive) it.copy(collapsed = false) else it
            }))
            RevealSelectedItem(listState, page.id to filteredLayers.map(InkLayer::id), activeLayerId,
                filteredLayers.indexOfFirst { it.id == activeLayerId }, enabled = drag.origin == null)
            // When the list first appears, its rows fill in a few per frame instead of all in one
            // long frame; until then a row is a blank strip of the same height.
            var rowsReady by remember { mutableIntStateOf(LAYER_ROWS_PER_FRAME) }
            LaunchedEffect(Unit) {
                while (rowsReady < filteredLayers.size) {
                    withFrameNanos {}
                    kotlinx.coroutines.delay(LAYER_ROW_PAUSE_MS)
                    rowsReady += LAYER_ROWS_PER_FRAME
                }
                rowsReady = Int.MAX_VALUE
            }
            val rowIndex = filteredLayers.withIndex().associate { (index, layer) -> layer.id to index }
            val switchColumns = LayerSwitchColumns(
                rows = { drag.rows.filterValues { it.top < drag.viewport.bottom && it.bottom > drag.viewport.top } },
                layers = { page.layers }, onVisibility = onVisibility, onSolo = onSolo,
                // A press on a picked layer keeps the pick, as a right click does in the palette.
                onSelect = { if (it != activeLayerId && it !in selectedLayerIds) { onSecondarySelection(emptySet()); onSelect(it) } },
                selectionStroke = {
                    var picked = selectedLayerIds
                    LayerSwitchStroke({ it in picked }) { id, on ->
                        if (id != activeLayerId && page.layers.any { it.id == id && it.role != LayerRole.BACKGROUND }) {
                            picked = if (on) picked + id else picked - id
                            onSecondarySelection(picked)
                        }
                    }
                },
            )
            LazyColumn(listModifier.onGloballyPositioned { drag.viewport = it.boundsInRoot() }.layerPanelDrag(drag).semantics { contentDescription = description }, state = listState, contentPadding = PaddingValues(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                if (!layerSearch.isActive) audioLayerRows(page, rowHeight)
                items(filteredLayers, key = { it.id }) { layer ->
                    if ((rowIndex[layer.id] ?: 0) >= rowsReady) {
                        Box(Modifier.fillMaxWidth().height(rowHeight).background(Paper))
                        return@items
                    }
                    var menu by remember { mutableStateOf(false) }
                    var maskMenu by remember { mutableStateOf(false) }
                    var contentsMenu by remember { mutableStateOf(false) }
                    var rulerMenu by remember { mutableStateOf(false) }
                    var frameMenu by remember { mutableStateOf(false) }
                    var paletteColorMenu by remember { mutableStateOf(false) }
                    DisposableEffect(layer.id) { onDispose { drag.rows.remove(layer.id); drag.pictures.remove(layer.id) } }
                    val folderTargets = LayerHierarchy.availableFolders(page.layers, layer.id)
                    val selected = layer.id == activeLayerId || layer.id in selectedLayerIds
                    val depth = LayerHierarchy.depth(page.layers, layer)
                    val swipeActions = buildList<Pair<String, () -> Unit>> {
                        add((if (layer.locked) tr("Unlock", "解锁") else tr("Lock", "锁定")) to { onLock(layer.id) })
                        if (layer.role != LayerRole.BACKGROUND) add(tr("Duplicate", "复制") to { onDuplicate(layer.id) })
                        if (app.inkloom.document.LayerDeletion.allowed(layer)) add(tr("Delete", "删除") to { onDelete(layer.id) })
                    }
                    val layerRowDescription = tr("Select layer", "选择图层")
                    val clippedDescription = tr("Clipped to layer below", "已剪贴到下方图层")
                    val rowInk = if (layer.id == activeLayerId) Color.White else Ink
                    LayerRowActions(swipeActions, destructiveLabel = tr("Delete", "删除"), onSelectSecondary = {
                        if (layer.id != activeLayerId && layer.role != LayerRole.BACKGROUND) {
                            onSecondarySelection(app.inkloom.document.LayerSecondarySelection.toggle(activeLayerId, selectedLayerIds, layer.id))
                        }
                    }) {
                    Row(
                        Modifier.fillMaxWidth().semantics { contentDescription = "${layerRowDescription} ${layer.name}"; this.selected = layer.id == activeLayerId }.onGloballyPositioned { drag.rows[layer.id] = it.boundsInRoot() }.height(rowHeight).background(if (drag.drop == LayerDrop(layer.id, LayerDropPosition.INSIDE)) SageContainer else if (layer.id == activeLayerId) Sage else if (selected) SageContainer else Paper).drawWithContent {
                            drawContent()
                            drawLine(OutlineSoft, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                            val destination = drag.drop
                            if (destination?.targetId == layer.id && destination.position != LayerDropPosition.INSIDE) {
                                val y = if (destination.position == LayerDropPosition.ABOVE) 1.dp.toPx() else size.height - 1.dp.toPx()
                                drawLine(Ink, Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
                            }
                        }.combinedClickable(
                            onClick = {
                                onSecondarySelection(emptySet())
                                onSelect(layer.id)
                            },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(4.dp).fillMaxHeight().background(layerPaletteColor(app.inkloom.document.LayerPaletteDisplay.rowColor(page.layers, layer))))
                        LayerEyeColumn(layer, switchColumns)
                        if (metrics.layerSelectColumn) LayerSelectColumn(layer, checked = selected, enabled = layer.id == activeLayerId || layer.role != LayerRole.BACKGROUND,
                            onToggle = {
                                if (layer.id != activeLayerId && layer.role != LayerRole.BACKGROUND)
                                    onSecondarySelection(app.inkloom.document.LayerSecondarySelection.toggle(activeLayerId, selectedLayerIds, layer.id))
                            }, columns = switchColumns)
                        Spacer(Modifier.width(metrics.layerIndent + metrics.layerIndentPerDepth * depth))
                        // A clipped layer is marked beside its thumbnail and stepped in under its base.
                        if (layer.clippedToBelow) Box(Modifier.padding(end = 3.dp).width(3.dp).height(thumbnailSize)
                            .background(app.inkloom.ui.theme.Accent).semantics { contentDescription = clippedDescription })
                        if (layer.role == LayerRole.FOLDER) {
                            val folderDescription = "${if (layer.collapsed) tr("Expand folder", "展开文件夹") else tr("Collapse folder", "折叠文件夹")} ${layer.name}"
                            Box(Modifier.width(16.dp).fillMaxHeight().semantics { contentDescription = folderDescription }
                                .clickable { onToggleFolderCollapsed(layer.id) }, contentAlignment = Alignment.Center) {
                                Icon(if (layer.collapsed) InkloomIcons.ChevronRight else InkloomIcons.ChevronDown, null, Modifier.size(14.dp), tint = rowInk)
                            }
                        }
                        if (settings.layerShowThumbnails) {
                            val thumbnailDescription = when (layer.role) {
                                LayerRole.FOLDER -> "${tr("Toggle folder", "折叠或展开文件夹")} ${layer.name}"
                                LayerRole.ADJUSTMENT -> "${tr("Edit adjustment", "编辑调整参数")} ${layer.name}"
                                else -> if (layer.generator != null || layer.figure != null) "${tr("Edit layer settings", "编辑图层设置")} ${layer.name}"
                                    else "${tr("Layer content", "图层内容")} ${layer.name}"
                            }
                            if (drag.peek == layer.id) LayerPeek(page, layer)
                            Surface(Modifier.size(thumbnailSize).then(if (hasLayerPicture(layer)) Modifier.onGloballyPositioned { drag.pictures[layer.id] = it.boundsInRoot() } else Modifier)
                                .semantics { contentDescription = thumbnailDescription }.clickable {
                                when (layer.role) {
                                    LayerRole.FOLDER -> onToggleFolderCollapsed(layer.id)
                                    LayerRole.ADJUSTMENT -> if (!LayerHierarchy.effectiveLocked(page.layers, layer)) { onSecondarySelection(emptySet()); onSelect(layer.id); onEditAdjustment(layer.id) }
                                    else -> { onSecondarySelection(emptySet()); onSelect(layer.id)
                                        if ((layer.generator != null || layer.figure != null) && !LayerHierarchy.effectiveLocked(page.layers, layer)) onEditGenerated(layer.id) }
                                }
                            }, shape = RoundedCornerShape(1.dp), color = Paper, border = androidx.compose.foundation.BorderStroke(
                                if (layer.id == activeLayerId && editingMaskId != layer.id) 2.dp else 1.dp, if (selected) Ink else MutedInk)) {
                                if (layer.role == LayerRole.ADJUSTMENT) Box(Modifier.fillMaxSize().background(Workspace), contentAlignment = Alignment.Center) {
                                    Icon(InkloomIcons.Properties, null, Modifier.size(24.dp), tint = Ink)
                                }
                                else if (layer.role !in setOf(LayerRole.BACKGROUND, LayerRole.FOLDER)) LayerContentPreview(page, layer, Modifier.fillMaxSize())
                                else if (layer.role == LayerRole.BACKGROUND) Box(Modifier.fillMaxSize().background(Color(
                                    (page.background as? PageBackground.Paper)?.colorArgb?.toInt() ?: android.graphics.Color.WHITE)))
                                else Box(contentAlignment = Alignment.Center) {
                                    Icon(if (layer.collapsed) InkloomIcons.Folder else InkloomIcons.Folder, null, Modifier.size(24.dp), tint = Ink)
                                }
                            }
                        layer.mask?.let { mask ->
                            val maskDescription = "${tr("Edit layer mask", "编辑图层蒙版")} ${layer.name}"
                            Box(Modifier.size(40.dp).semantics { contentDescription = maskDescription }
                                .clickable { onMaskCommand(layer.id, LayerMaskCommand.EDIT) }, contentAlignment = Alignment.Center) {
                                LayerMaskThumbnailView(mask, Modifier.size(28.dp).border(
                                    if (editingMaskId == layer.id) 2.dp else 1.dp,
                                    if (editingMaskId == layer.id) Ink else MutedInk.copy(alpha = .45f), RoundedCornerShape(2.dp)))
                            }
                        }
                        }
                        Spacer(Modifier.width(metrics.layerNameGap))
                        val reorderDescription = "${tr("Reorder layer", "拖动排序图层")} ${layer.name}"
                        // The name, with the blend mode and opacity under it.
                        Column(Modifier.weight(1f).semantics { contentDescription = reorderDescription }.layerNameDoubleTap { inlineRename = layer.id }) {
                            val shownName = LayerDisplayName.of(layer.name, LocalUiLanguage.current)
                            if (inlineRename == layer.id) LayerNameField(layer.name) { name ->
                                inlineRename = null
                                name?.let { onRename(layer.id, it) }
                            } else Text(if (drag.origin == layer.id) "↕ $shownName" else shownName, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                fontSize = 13.sp, lineHeight = 16.sp, color = rowInk)
                            if (settings.layerShowDetails && layer.role != LayerRole.BACKGROUND) Text(
                                "${LayerBlendModeDisplayName.of(layer, LocalUiLanguage.current)}  ${(layer.opacity * 100).roundToInt()}%",
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                fontSize = 10.sp, lineHeight = 12.sp, color = if (layer.id == activeLayerId) rowInk.copy(alpha = .75f) else MutedInk,
                            )
                        }
                        if (layer.locked) Icon(InkloomIcons.Lock, tr("Locked", "已锁定"), Modifier.size(15.dp), tint = MutedInk)
                        if (layer.reference) Icon(InkloomIcons.Bulb, tr("Reference layer", "参考图层"), Modifier.size(15.dp), tint = MutedInk)
                        if (layer.draft) Icon(InkloomIcons.Pen, tr("Draft layer", "草稿图层"), Modifier.size(15.dp), tint = MutedInk)
                        if (layer.drawingAssist) Icon(InkloomIcons.MagicWand, tr("Drawing Assist", "绘图辅助"), Modifier.size(15.dp), tint = MutedInk)
                        layer.colorReplacement?.let { color ->
                            val layerColorDescription = "${tr("Layer color", "图层颜色")} ${layer.name}"
                            IconButton({ onLayerColor(layer.id, null) }, Modifier.size(26.dp)) {
                                Box(Modifier.size(13.dp).background(Color(color.darkArgb.toInt()), RoundedCornerShape(3.dp))
                                    .semantics { contentDescription = layerColorDescription })
                            }
                        }
                        if (layer.vector != null) Icon(InkloomIcons.Gesture, tr("Vector layer", "矢量图层"), Modifier.size(15.dp), tint = MutedInk)
                        if (layer.rulers?.isEmpty == false) Box {
                            var rulerIconMenu by remember { mutableStateOf(false) }
                            IconButton({ rulerIconMenu = true }, Modifier.size(26.dp)) {
                                Icon(InkloomIcons.Ruler, "${tr("Ruler", "尺规")} ${layer.name}", Modifier.size(15.dp),
                                    tint = if (layer.rulers.visible) Ink else MutedInk.copy(alpha = .5f))
                            }
                            DropdownMenu(rulerIconMenu, { rulerIconMenu = false }) {
                                LayerRulerMenuItems(layer, LocalUiLanguage.current) { action -> rulerIconMenu = false; onRulerAction(layer.id, action) }
                            }
                        }
                        val layerActionsDescription = "${tr("Layer actions", "图层操作")} ${layer.name}"
                        Box(Modifier.semantics { contentDescription = layerActionsDescription }) {
                            IconButton(onClick = { menu = true }, modifier = Modifier.size(metrics.layerMenuWidth, 32.dp)) { Icon(InkloomIcons.MoreVertical, tr("Layer actions", "图层操作"), tint = rowInk) }
                            DropdownMenu(frameMenu, { frameMenu = false }) {
                                listOf(FrameAction.DIVIDE_EQUALLY to tr("Divide frame border equally…", "等分分格…"),
                                    FrameAction.COMBINE to tr("Combine selected frames", "合并所选分格"),
                                    FrameAction.DELETE_SELECTED to tr("Delete selected frames", "删除所选分格"),
                                    FrameAction.SETTINGS to tr("Frame border settings…", "分格框线设置…"),
                                    FrameAction.REMOVE_BORDER to tr("Delete frame border", "删除分格框线")).forEach { (action, label) ->
                                    StudioMenuItem(text = { Text(label) }, onClick = { frameMenu = false; onFrameAction(layer.id, action) })
                                }
                            }
                            DropdownMenu(rulerMenu, { rulerMenu = false }) {
                                LayerRulerMenuItems(layer, LocalUiLanguage.current) { action -> rulerMenu = false; onRulerAction(layer.id, action) }
                            }
                            DropdownMenu(maskMenu, { maskMenu = false }) {
                                LayerMaskMenuItems(
                                    layer = layer,
                                    transferTargets = page.layers.filter { candidate ->
                                        candidate.id != layer.id && candidate.role != LayerRole.BACKGROUND && candidate.mask == null &&
                                            !LayerHierarchy.effectiveLocked(page.layers, candidate)
                                    },
                                    onTransfer = { targetId, copy ->
                                        maskMenu = false
                                        onMaskTransfer(layer.id, targetId, copy)
                                    },
                                    onExpression = {
                                        maskMenu = false
                                        expressionLayer = layer
                                        expressionGradients = layer.mask?.showGradients ?: true
                                        expressionThreshold = (layer.mask?.expressionThreshold ?: 128).toFloat()
                                    },
                                ) { command -> maskMenu = false; onMaskCommand(layer.id, command) }
                            }
                            DropdownMenu(paletteColorMenu, { paletteColorMenu = false }) {
                                LayerPaletteColor.entries.forEach { color ->
                                    StudioMenuItem(
                                        text = { Text(layerPaletteColorName(color)) },
                                        leadingIcon = {
                                            Box(Modifier.size(16.dp).background(layerPaletteColor(color), CircleShape)
                                                .border(1.dp, OutlineSoft, CircleShape))
                                        },
                                        trailingIcon = { if (layer.paletteColor == color) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                                        onClick = { paletteColorMenu = false; onPaletteColor(layer.id, color) },
                                    )
                                }
                                HorizontalDivider(color = OutlineSoft)
                                StudioMenuItem(text = { Text(tr("Display palette color in parent folder", "在父文件夹中显示图层颜色标签")) },
                                    enabled = layer.parentId != null,
                                    trailingIcon = { if (layer.paletteColorOnFolder) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                                    onClick = { paletteColorMenu = false; onPaletteDisplay(layer.id, !layer.paletteColorOnFolder, layer.paletteColorOnCanvas) })
                                StudioMenuItem(text = { Text(tr("Display palette color on canvas", "在画布上显示图层颜色标签")) },
                                    trailingIcon = { if (layer.paletteColorOnCanvas) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                                    onClick = { paletteColorMenu = false; onPaletteDisplay(layer.id, layer.paletteColorOnFolder, !layer.paletteColorOnCanvas) })
                            }
                            DropdownMenu(contentsMenu, { contentsMenu = false }) {
                                listOf(
                                    app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE to tr("Create selection", "创建选区"),
                                    app.inkloom.engine.v5.surface.MaskComposeMode.ADD to tr("Add to selection", "添加到选区"),
                                    app.inkloom.engine.v5.surface.MaskComposeMode.SUBTRACT to tr("Subtract from selection", "从选区减去"),
                                    app.inkloom.engine.v5.surface.MaskComposeMode.INTERSECT to tr("Intersect selection", "与选区交集"),
                                ).forEach { (mode, label) ->
                                    StudioMenuItem(text = { Text(label) },
                                        enabled = mode == app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE || hasSelection,
                                        onClick = { contentsMenu = false; onSelectContents(layer.id, mode) })
                                }
                                val commands = LocalEditorBridge.current?.commandHost
                                StudioMenuItem(text = { Text(tr("Convert to selection layer", "转换为选区图层")) }, enabled = hasSelection && commands != null,
                                    onClick = { contentsMenu = false; commands?.registry?.run(app.inkloom.settings.CommandCatalog.TO_SELECTION_LAYER) })
                                if (layer.selectionLayer) StudioMenuItem(text = { Text(tr("Convert selection layer to selection", "将选区图层转换为选区")) },
                                    onClick = { contentsMenu = false; onSelectContents(layer.id, app.inkloom.engine.v5.surface.MaskComposeMode.REPLACE) })
                            }
                            DropdownMenu(menu, { menu = false }) {
                                StudioMenuItem(text = { Text(if (layer.locked) tr("Unlock", "解锁") else tr("Lock", "锁定")) }, onClick = { menu = false; onLock(layer.id) })
                                if (layer.role == LayerRole.ADJUSTMENT) StudioMenuItem(text = { Text(tr("Edit adjustment", "编辑调整参数")) }, enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onEditAdjustment(layer.id) })
                                if (layer.generator != null || layer.figure != null) StudioMenuItem(text = { Text(tr("Edit layer settings", "编辑图层设置")) }, enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onEditGenerated(layer.id) })
                                if (layer.animation != null) StudioMenuItem(text = { Text(tr("Animation timeline…", "动画时间轴…")) }, onClick = { menu = false; onAnimationTimeline(layer.id) })
                                if (layer.frame != null) StudioMenuItem(text = { Text(tr("Frames", "分格")) }, trailingIcon = { Icon(InkloomIcons.ChevronRight, null) },
                                    onClick = { menu = false; frameMenu = true })
                                if (layer.frameBorderOf == null && page.layers.any { it.id == layer.parentId && it.frame != null }) StudioMenuItem(
                                    text = { Text(if (layer.outsideFrame) tr("Mask outside frame", "遮盖分格外") else tr("Show outside frame", "显示到分格外")) },
                                    onClick = { menu = false; onFrameAction(layer.id, FrameAction.TOGGLE_OUTSIDE) })
                                if (layer.role != LayerRole.BACKGROUND) StudioMenuItem(text = { Text(tr("Ruler", "尺规")) }, trailingIcon = { Icon(InkloomIcons.ChevronRight, null) },
                                    onClick = { menu = false; rulerMenu = true })
                                if (layer.vector != null) StudioMenuItem(text = { Text(tr("Vector lines…", "矢量线条…")) }, enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onSelect(layer.id); onEditVector(layer.id) })
                                if (layer.generator != null || layer.vector != null || layer.figure != null)
                                    StudioMenuItem(text = { Text(tr("Rasterize", "栅格化")) }, enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onRasterize(layer.id) })
                                if (layer.isPaintSurfaceLayer()) StudioMenuItem(text = { Text(if (layer.alphaLock) tr("Unlock alpha", "解锁透明度") else tr("Lock alpha", "锁定透明度")) }, onClick = { menu = false; onToggleAlphaLock(layer.id) })
                                if (layer.isPaintSurfaceLayer() && layer.generator == null && layer.vector == null && layer.figure == null) StudioMenuItem(text = { Text(tr("Convert layer…", "转换图层…")) },
                                    enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onConvertLayer(layer.id) })
                                if (layer.isPaintSurfaceLayer()) StudioMenuItem(text = { Text(tr("LT conversion…", "LT 转换…")) },
                                    onClick = { menu = false; onLineTone(layer.id) })
                                if (layer.isPaintSurfaceLayer() && layer.generator == null && layer.vector == null && layer.figure == null) StudioMenuItem(text = { Text(tr("Convert to vector layer", "转换为矢量图层")) },
                                    enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onConvertToVector(layer.id) })
                                if (layer.isPaintSurfaceLayer() && layer.generator == null && layer.vector == null && layer.rasterTileSurface != null) StudioMenuItem(text = { Text(tr("Convert to file object…", "转换为文件对象…")) },
                                    enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; onConvertToFileObject(layer.id) })
                                if (layer.canClipToBelow()) StudioMenuItem(text = { Text(if (layer.clippedToBelow) tr("Stop clipping", "取消剪贴") else tr("Clipping mask", "剪贴蒙版")) }, onClick = { menu = false; onToggleClippedToBelow(layer.id) })
                                if (layer.role != LayerRole.BACKGROUND) StudioMenuItem(text = { Text(if (layer.reference) tr("Unset reference layer", "取消参考图层") else tr("Set as reference layer", "设为参考图层")) }, onClick = { menu = false; onToggleReference(layer.id) })
                                if (layer.role != LayerRole.BACKGROUND) StudioMenuItem(text = { Text(if (layer.draft) tr("Unset draft layer", "取消草稿图层") else tr("Set as draft layer", "设为草稿图层")) }, onClick = { menu = false; onToggleDraft(layer.id) })
                                if (layer.isPaintSurfaceLayer()) StudioMenuItem(text = { Text(if (layer.drawingAssist) tr("Turn off Drawing Assist", "关闭绘图辅助") else tr("Turn on Drawing Assist", "开启绘图辅助")) }, onClick = { menu = false; onToggleDrawingAssist(layer.id) })
                                if (layer.isPaintSurfaceLayer() || layer.role == LayerRole.FOLDER) StudioMenuItem(text = { Text(tr("Select contents", "选取内容")) }, trailingIcon = { Icon(InkloomIcons.ChevronRight, null) }, onClick = { menu = false; contentsMenu = true })
                                if (layer.role != LayerRole.BACKGROUND) StudioMenuItem(text = { Text(tr("Mask", "蒙版")) }, trailingIcon = { Icon(InkloomIcons.ChevronRight, null) }, onClick = { menu = false; maskMenu = true })
                                StudioMenuItem(text = { Text(tr("Palette color", "图层颜色标签")) }, trailingIcon = { Icon(InkloomIcons.ChevronRight, null) }, onClick = { menu = false; paletteColorMenu = true })
                                if (layer.isPaintSurfaceLayer()) StudioMenuItem(text = { Text(tr("Layer color", "图层颜色")) },
                                    trailingIcon = { if (layer.colorReplacement != null) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
                                    onClick = { menu = false; onLayerColor(layer.id, if (layer.colorReplacement != null) null else DEFAULT_LAYER_COLOR) })
                                if (layer.canHavePropertyEffects()) StudioMenuItem(text = { Text(tr("Layer property…", "图层属性…")) },
                                    enabled = !LayerHierarchy.effectiveLocked(page.layers, layer), onClick = { menu = false; effectsLayer = layer })
                                StudioMenuItem(text = { Text(tr("Rename", "重命名")) }, onClick = { menu = false; inlineRename = layer.id })
                                if (layer.role == LayerRole.FOLDER) StudioMenuItem(text = { Text(if (layer.collapsed) tr("Expand folder", "展开文件夹") else tr("Collapse folder", "折叠文件夹")) }, onClick = { menu = false; onToggleFolderCollapsed(layer.id) })
                                if (layer.role != LayerRole.BACKGROUND) StudioMenuItem(text = { Text(tr("Group layer", "编组图层")) }, onClick = { menu = false; onGroupSelected(layer.id, setOf(layer.id)) })
                                if (layer.role == LayerRole.FOLDER) StudioMenuItem(text = { Text(tr("Ungroup layer folder", "解除图层分组")) }, onClick = { menu = false; onUngroup(layer.id) })
                                if (layer.parentId != null) StudioMenuItem(text = { Text(tr("Move out of folder", "移出文件夹")) }, onClick = { menu = false; moveInto(layer, null) })
                                folderTargets.forEach { folder -> StudioMenuItem(text = { Text("${tr("Move into", "移入")} ${folder.name}") }, onClick = { menu = false; moveInto(layer, folder) }) }
                                StudioMenuItem(text = { Text(tr("Move up", "上移")) }, enabled = siblingDrop(layer, 1) != null, onClick = { menu = false; siblingDrop(layer, 1)?.let { onRelocate(layer.id, setOf(layer.id), it) } })
                                StudioMenuItem(text = { Text(tr("Move down", "下移")) }, enabled = siblingDrop(layer, -1) != null, onClick = { menu = false; siblingDrop(layer, -1)?.let { onRelocate(layer.id, setOf(layer.id), it) } })
                                if (layer.role != LayerRole.BACKGROUND) StudioMenuItem(text = { Text(tr("Duplicate", "复制")) }, onClick = { menu = false; onDuplicate(layer.id) })
                                if (layer.isPaintSurfaceLayer()) StudioMenuItem(text = { Text(tr("Clear", "清除")) }, onClick = { menu = false; onClear(layer.id) })
                                if (layer.isPaintSurfaceLayer()) StudioMenuItem(text = { Text(tr("Merge down", "向下合并")) }, onClick = { menu = false; onMergeDown(layer.id) })
                                if (app.inkloom.document.LayerDeletion.allowed(layer)) StudioMenuItem(text = { Text(tr("Delete", "删除")) }, onClick = { menu = false; onDelete(layer.id) })
                            }
                        }
                    }
                    }
                }
            }
            }
            if (settings.layerPanelDualList) {
                var splitFraction by remember(settings.layerPanelSplitFraction) { mutableFloatStateOf(settings.layerPanelSplitFraction) }
                BoxWithConstraints(Modifier.weight(1f)) {
                    val availableHeight = (maxHeight - 10.dp).coerceAtLeast(80.dp)
                    val containerHeightPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
                    Column(Modifier.fillMaxSize()) {
                        renderLayerList(Modifier.fillMaxWidth().height(availableHeight * splitFraction), primaryListState, primaryDrag, layerListDescription)
                        Box(Modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = resizeLayerListsDescription }
                            .pointerInput(containerHeightPx) {
                                detectDragGestures(
                                    onDragEnd = { onSettingsChange(settings.copy(layerPanelSplitFraction = splitFraction)) },
                                    onDragCancel = { splitFraction = settings.layerPanelSplitFraction },
                                ) { change, amount ->
                                    change.consume()
                                    splitFraction = (splitFraction + amount.y / containerHeightPx).coerceIn(.2f, .8f)
                                }
                            }.drawWithContent {
                                drawLine(OutlineSoft, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx())
                            })
                        renderLayerList(Modifier.fillMaxWidth().weight(1f), secondaryListState, secondaryDrag, secondaryLayerListDescription)
                    }
                }
            } else {
                renderLayerList(Modifier.weight(1f), primaryListState, primaryDrag, layerListDescription)
            }
            if (settings.layerShowCommands && settings.layerCommandsAtBottom) {
                HorizontalDivider(color = OutlineSoft)
                commands(true)
            }
        }
    }
    effectsLayer?.let { layer -> LayerPropertyDialog(layer.propertyEffects, layer.colorReplacement.takeIf { layer.isPaintSurfaceLayer() },
        brushColor, secondaryBrushColor, onDismiss = { effectsLayer = null }, allowTexture = layer.isPaintSurfaceLayer(),
        allowLayerColor = layer.isPaintSurfaceLayer()) { effects, color ->
        if (effects != layer.propertyEffects) onLayerEffects(layer.id, effects)
        if (layer.isPaintSurfaceLayer() && color != layer.colorReplacement) onLayerColor(layer.id, color)
        effectsLayer = null
    } }
    expressionLayer?.let { layer -> StudioDialog(
        onDismissRequest = { expressionLayer = null },
        title = { Text(tr("Mask expression", "蒙版表达")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val switchDescription = tr("Show mask gradients switch", "显示蒙版渐变开关")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Show gradients", "显示渐变"), Modifier.weight(1f))
                Switch(expressionGradients, { expressionGradients = it },
                    modifier = Modifier.semantics { contentDescription = switchDescription })
            }
            if (!expressionGradients) {
                Text("${tr("Threshold", "阈值")} ${expressionThreshold.roundToInt()} / 255")
                Slider(expressionThreshold, { expressionThreshold = it }, valueRange = 0f..255f,
                    modifier = Modifier.width(260.dp))
            }
        } },
        confirmButton = { TextButton(onClick = {
            onMaskExpression(layer.id, expressionGradients, expressionThreshold.roundToInt())
            expressionLayer = null
        }) { Text(tr("Apply", "应用")) } },
        dismissButton = { TextButton(onClick = { expressionLayer = null }) { Text(tr("Cancel", "取消")) } },
    ) }
}

/** How many layer rows are filled in per frame when the layer list first appears. */
private const val LAYER_ROWS_PER_FRAME = 4
private const val LAYER_ROW_PAUSE_MS = 40L
