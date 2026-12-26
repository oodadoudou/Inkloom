package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkLayer
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerHierarchy
import app.inkloom.document.LayerMaskCommand
import app.inkloom.document.LayerRole
import app.inkloom.document.RasterLayerMergeOperation
import app.inkloom.document.isPaintSurfaceLayer
import app.inkloom.settings.AppSettings
import app.inkloom.settings.LayerRowDensity
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer

/** What the layer palette's commands do to the current layer and the palette. */
internal class LayerCommands(
    val onAdd: () -> Unit,
    val onFolder: () -> Unit,
    val onAdjustment: (LayerAdjustmentKind) -> Unit,
    val onGenerated: (GeneratedLayerKind) -> Unit,
    val onVector: () -> Unit,
    val onFrameFolder: () -> Unit,
    val onFigure: () -> Unit,
    val onAnimation: () -> Unit,
    val onAlphaLock: () -> Unit,
    val onReference: () -> Unit,
    val onDraft: () -> Unit,
    val onMask: (LayerMaskCommand) -> Unit,
    val onDuplicate: () -> Unit,
    val onMergeDown: () -> Unit,
    val onDelete: () -> Unit,
    val onMerge: (RasterLayerMergeOperation) -> Unit,
    val canMergeSelected: Boolean,
    val onBulk: (LayerBulkAction) -> Unit,
    val onLayerComps: () -> Unit,
    val layerPickMode: Boolean,
    val onLayerPickMode: (Boolean) -> Unit,
    val searchOpen: Boolean,
    val onSearch: () -> Unit,
)

/** The pages of the layer menu: the commands, then each group of more of them. */
private enum class LayerMenuPage { MAIN, ADJUSTMENT, NEW, MASK, MERGE, DISPLAY }

/**
 * Layer command bar: new layer, new folder, new special layer, mask, merge down and delete, then
 * "…" for everything else; clip and the locks are on the property bar. One row, or two in a narrow
 * column ([PanelMetrics.layerSwitchRows]) so every button stays on screen. [commandsShown] false
 * keeps only "…".
 */
@Composable
internal fun LayerCommandRow(
    layer: InkLayer?,
    layers: List<InkLayer>,
    settings: AppSettings,
    onSettingsChange: (AppSettings) -> Unit,
    commands: LayerCommands,
    commandsShown: Boolean,
) {
    val content = layer?.isPaintSurfaceLayer() == true
    val editable = layer != null && layer.role != LayerRole.BACKGROUND && !LayerHierarchy.effectiveLocked(layers, layer)
    val create: @Composable () -> Unit = {
        // Alt with the button opens the New layer dialog first.
        LayerCommandIcon(InkloomIcons.DocumentAdd, tr("Add layer", "添加图层"), true, false,
            onAltClick = { LayerDialogState.openNewLayer(NewLayerKind.RASTER, commands.onAdd) }, onClick = commands.onAdd)
        LayerCommandIcon(InkloomIcons.FolderAdd, tr("Add layer group", "添加图层组"), true, false,
            onAltClick = { LayerDialogState.openNewLayer(NewLayerKind.FOLDER, commands.onFolder) }, onClick = commands.onFolder)
        NewSpecialLayerButton(commands)
        LayerMaskButton(layer, editable, commands)
    }
    val change: @Composable () -> Unit = {
        LayerCommandIcon(InkloomIcons.Merge, tr("Merge active layer down", "当前图层向下合并"), editable && content, false, onClick = commands.onMergeDown)
        LayerCommandIcon(InkloomIcons.Trash, tr("Delete active layer", "删除当前图层"),
            editable && layer?.let(app.inkloom.document.LayerDeletion::allowed) == true, false, onClick = commands.onDelete)
    }
    val menu: @Composable () -> Unit = { LayerMenuButton(layer, editable, content, settings, onSettingsChange, commands) }
    val row = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
    if (commandsShown && panelMetrics.layerSwitchRows) Column {
        Row(row.height(32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { create() }
        Row(row.height(32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            // Four slots, under the four buttons above.
            change(); Spacer(Modifier.size(30.dp)); menu()
        }
    } else Row(row.height(36.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (commandsShown) Arrangement.SpaceBetween else Arrangement.End) {
        if (commandsShown) { create(); change() }
        menu()
    }
}

/** The current layer's mask: create one from the selection, or edit, apply and delete it. */
@Composable
private fun LayerMaskButton(layer: InkLayer?, editable: Boolean, commands: LayerCommands) {
    var open by remember(layer?.id) { mutableStateOf(false) }
    Box {
        LayerCommandIcon(InkloomIcons.Mask, tr("Layer mask", "图层蒙版"), editable, layer?.mask != null) { open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            layer?.let { LayerMaskMenuItems(it) { command -> open = false; commands.onMask(command) } }
        }
    }
}

/** New vector, fill, gradient, tone and other layers that have their own kind. */
@Composable
private fun NewSpecialLayerButton(commands: LayerCommands) {
    var open by remember { mutableStateOf(false) }
    var adjustments by remember { mutableStateOf(false) }
    Box {
        LayerCommandIcon(InkloomIcons.Fill, tr("Add vector, fill, gradient or tone layer", "添加矢量、填充、渐变或网点图层"), true, false) { adjustments = false; open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            if (adjustments) {
                MenuBack(tr("Adjustment layer", "调整图层")) { adjustments = false }
                LayerAdjustmentKind.entries.forEach { kind ->
                    StudioMenuItem(text = { Text(adjustmentName(kind, LocalUiLanguage.current)) }, onClick = { open = false; commands.onAdjustment(kind) })
                }
                return@DropdownMenu
            }
            NewLayerItems(commands) { open = false }
            MenuForward(tr("Add adjustment layer", "添加调整图层")) { adjustments = true }
        }
    }
}

@Composable
private fun NewLayerItems(commands: LayerCommands, close: () -> Unit) {
    StudioMenuItem(text = { Text(tr("Raster layer…", "栅格图层…")) }, onClick = { close(); LayerDialogState.openNewLayer(NewLayerKind.RASTER, commands.onAdd) })
    StudioMenuItem(text = { Text(tr("Vector layer…", "矢量图层…")) }, onClick = { close(); LayerDialogState.openNewLayer(NewLayerKind.VECTOR, commands.onVector) })
    StudioMenuItem(text = { Text(tr("Layer folder…", "图层文件夹…")) }, onClick = { close(); LayerDialogState.openNewLayer(NewLayerKind.FOLDER, commands.onFolder) })
    listOf(GeneratedLayerKind.FILL to tr("Fill layer", "填充图层"), GeneratedLayerKind.GRADIENT to tr("Gradient layer", "渐变图层"),
        GeneratedLayerKind.TONE to tr("Tone layer", "网点图层"), GeneratedLayerKind.PAPER to tr("Paper", "纸张"),
        GeneratedLayerKind.EFFECT_LINES to tr("Effect lines", "效果线")).forEach { (kind, label) ->
        StudioMenuItem(text = { Text(label) }, onClick = { close(); commands.onGenerated(kind) })
    }
    StudioMenuItem(text = { Text(tr("Frame border folder…", "分格文件夹…")) }, onClick = { close(); commands.onFrameFolder() })
    StudioMenuItem(text = { Text(tr("3D drawing figure…", "3D 素描人偶…")) }, onClick = { close(); commands.onFigure() })
    StudioMenuItem(text = { Text(tr("Animation folder", "动画文件夹")) }, onClick = { close(); commands.onAnimation() })
    StudioMenuItem(text = { Text(tr("Audio…", "音频…")) }, onClick = { close(); MediaState.request(app.inkloom.settings.MediaCommands.NEW_AUDIO_LAYER) })
}

/** "…": every other layer command, grouped, one level deep. */
@Composable
private fun LayerMenuButton(layer: InkLayer?, editable: Boolean, content: Boolean, settings: AppSettings,
                            onSettingsChange: (AppSettings) -> Unit, commands: LayerCommands) {
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(LayerMenuPage.MAIN) }
    fun run(action: () -> Unit) { open = false; action() }
    Box {
        IconButton({ page = LayerMenuPage.MAIN; open = true }, Modifier.size(30.dp)) {
            Icon(InkloomIcons.More, tr("Layer commands", "图层命令"), Modifier.size(20.dp), tint = Ink)
        }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            when (page) {
                LayerMenuPage.MAIN -> {
                    MenuForward(tr("New layer", "新建图层")) { page = LayerMenuPage.NEW }
                    MenuForward(tr("Add adjustment layer", "添加调整图层")) { page = LayerMenuPage.ADJUSTMENT }
                    StudioMenuItem(text = { Text(tr("Duplicate active layer", "复制当前图层")) }, enabled = editable, onClick = { run(commands.onDuplicate) })
                    if (layer != null && layer.role != LayerRole.BACKGROUND) MenuForward(tr("Active layer mask", "当前图层蒙版")) { page = LayerMenuPage.MASK }
                    MenuForward(tr("Layer merge commands", "图层合并命令")) { page = LayerMenuPage.MERGE }
                    HorizontalDivider()
                    MenuCheck(tr("Toggle reference", "切换参考图层"), layer?.reference == true, editable) { run(commands.onReference) }
                    MenuCheck(tr("Toggle draft", "切换草稿图层"), layer?.draft == true, editable) { run(commands.onDraft) }
                    MenuCheck(tr("Toggle alpha lock", "切换透明度锁定"), layer?.alphaLock == true, editable && content) { run(commands.onAlphaLock) }
                    HorizontalDivider()
                    MenuCheck(tr("Pick layer from canvas", "从画布点取图层"), commands.layerPickMode, true) { run { commands.onLayerPickMode(!commands.layerPickMode) } }
                    MenuCheck(tr("Search layers", "搜索图层"), commands.searchOpen, true) { run(commands.onSearch) }
                    StudioMenuItem(text = { Text(tr("Layer comps…", "图层复合…")) }, onClick = { run(commands.onLayerComps) })
                    MenuForward(tr("Layer list display", "图层列表显示")) { page = LayerMenuPage.DISPLAY }
                }
                LayerMenuPage.NEW -> {
                    MenuBack(tr("New layer", "新建图层")) { page = LayerMenuPage.MAIN }
                    NewLayerItems(commands) { open = false }
                }
                LayerMenuPage.ADJUSTMENT -> {
                    MenuBack(tr("Add adjustment layer", "添加调整图层")) { page = LayerMenuPage.MAIN }
                    LayerAdjustmentKind.entries.forEach { kind ->
                        StudioMenuItem(text = { Text(adjustmentName(kind, LocalUiLanguage.current)) }, onClick = { run { commands.onAdjustment(kind) } })
                    }
                }
                LayerMenuPage.MASK -> {
                    MenuBack(tr("Active layer mask", "当前图层蒙版")) { page = LayerMenuPage.MAIN }
                    layer?.let { LayerMaskMenuItems(it) { command -> run { commands.onMask(command) } } }
                }
                LayerMenuPage.MERGE -> {
                    MenuBack(tr("Layer merge commands", "图层合并命令")) { page = LayerMenuPage.MAIN }
                    StudioMenuItem(text = { Text(tr("Transfer to lower layer", "转移到下一图层")) }, onClick = { run { commands.onMerge(RasterLayerMergeOperation.TRANSFER_TO_LOWER) } })
                    StudioMenuItem(text = { Text(tr("Merge selected layers", "合并所选图层")) }, enabled = commands.canMergeSelected,
                        onClick = { run { commands.onMerge(RasterLayerMergeOperation.MERGE_SELECTED) } })
                    StudioMenuItem(text = { Text(tr("Merge visible layers", "合并可见图层")) }, onClick = { run { commands.onMerge(RasterLayerMergeOperation.MERGE_VISIBLE) } })
                    StudioMenuItem(text = { Text(tr("Merge visible to new layer", "合并可见图层副本")) }, onClick = { run { commands.onMerge(RasterLayerMergeOperation.MERGE_VISIBLE_COPY) } })
                    StudioMenuItem(text = { Text(tr("Flatten image", "平面化图像")) }, onClick = { run { commands.onMerge(RasterLayerMergeOperation.FLATTEN) } })
                    HorizontalDivider()
                    LayerBulkAction.entries.forEach { action ->
                        StudioMenuItem(text = { Text(layerBulkActionName(action)) }, onClick = { run { commands.onBulk(action) } })
                    }
                }
                LayerMenuPage.DISPLAY -> {
                    MenuBack(tr("Layer list display", "图层列表显示")) { page = LayerMenuPage.MAIN }
                    LayerDisplayItems(settings, onSettingsChange) { open = false }
                }
            }
        }
    }
}

@Composable
private fun LayerDisplayItems(settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, close: () -> Unit) {
    MenuCheck(tr("Two layer lists", "双图层列表"), settings.layerPanelDualList, true) { onSettingsChange(settings.copy(layerPanelDualList = !settings.layerPanelDualList)) }
    MenuCheck(tr("Show thumbnails", "显示缩略图"), settings.layerShowThumbnails, true) { onSettingsChange(settings.copy(layerShowThumbnails = !settings.layerShowThumbnails)) }
    val preferences = app.inkloom.settings.CanvasPreferences.decode(settings.canvasPreferences)
    val pictures = preferences.layerThumbnails
    fun draw(next: app.inkloom.settings.LayerThumbnailPreferences) = onSettingsChange(settings.copy(canvasPreferences = preferences.copy(layerThumbnails = next).encode()))
    MenuCheck(tr("Zoom thumbnails to content", "缩略图按内容放大"), pictures.toContent, settings.layerShowThumbnails) { draw(pictures.copy(toContent = !pictures.toContent)) }
    MenuCheck(tr("Thumbnails on white", "缩略图用白底"), pictures.white, settings.layerShowThumbnails) { draw(pictures.copy(white = !pictures.white)) }
    MenuCheck(tr("Show opacity and blend mode", "显示透明度和混合模式"), settings.layerShowDetails, true) { onSettingsChange(settings.copy(layerShowDetails = !settings.layerShowDetails)) }
    MenuCheck(tr("Show properties bar", "显示属性栏"), settings.layerShowProperties, true) { onSettingsChange(settings.copy(layerShowProperties = !settings.layerShowProperties)) }
    MenuCheck(tr("Show command bar", "显示命令栏"), settings.layerShowCommands, true) { onSettingsChange(settings.copy(layerShowCommands = !settings.layerShowCommands)) }
    MenuCheck(tr("Commands at bottom", "命令栏置于底部"), settings.layerCommandsAtBottom, true) { onSettingsChange(settings.copy(layerCommandsAtBottom = !settings.layerCommandsAtBottom)) }
    HorizontalDivider()
    LayerRowDensity.entries.forEach { density ->
        StudioMenuItem(
            text = { Text(when (density) {
                LayerRowDensity.COMPACT -> tr("Compact rows", "紧凑行")
                LayerRowDensity.COMFORTABLE -> tr("Comfortable rows", "标准行")
                LayerRowDensity.LARGE -> tr("Large rows", "大号行")
            }) },
            trailingIcon = { if (settings.layerRowDensity == density) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) },
            onClick = { onSettingsChange(settings.copy(layerRowDensity = density)); close() },
        )
    }
}

@Composable
private fun MenuForward(label: String, onClick: () -> Unit) =
    StudioMenuItem(text = { Text(label) }, trailingIcon = { Icon(InkloomIcons.ChevronRight, null, Modifier.size(16.dp)) }, onClick = onClick)

@Composable
private fun MenuBack(label: String, onClick: () -> Unit) {
    StudioMenuItem(text = { Text(label) }, leadingIcon = { Icon(InkloomIcons.ChevronLeft, null, Modifier.size(16.dp)) }, onClick = onClick)
    HorizontalDivider()
}

@Composable
private fun MenuCheck(label: String, checked: Boolean, enabled: Boolean, onClick: () -> Unit) =
    StudioMenuItem(text = { Text(label) }, enabled = enabled,
        trailingIcon = { if (checked) Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) }, onClick = onClick)

@Composable
private fun LayerCommandIcon(icon: ImageVector, description: String, enabled: Boolean, selected: Boolean,
    onAltClick: (() -> Unit)? = null, onClick: () -> Unit) {
    // A tap with Alt (Option) held, seen as the press arrives, takes the dialog route.
    var alt by remember { mutableStateOf(false) }
    val watchAlt = if (onAltClick == null) Modifier else Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press) alt = event.keyboardModifiers.isAltPressed
            }
        }
    }
    IconButton({ if (alt && onAltClick != null) onAltClick() else onClick() }, watchAlt.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) SageContainer else Color.Transparent), enabled = enabled) {
        Icon(icon, description, Modifier.size(20.dp), tint = if (!enabled) MutedInk.copy(alpha = .35f) else if (selected) Ink else MutedInk)
    }
}
