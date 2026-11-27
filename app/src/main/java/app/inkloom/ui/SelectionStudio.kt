package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.inkloom.settings.FloatingToolbarPlacement
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.SelectionLauncherLayout
import app.inkloom.settings.SelectionMode
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import kotlin.math.roundToInt

/** What the selection launcher does with the selection, and the selection commands of its menu. */
internal class SelectionLauncherActions(
    val onClear: () -> Unit,
    val onInvert: () -> Unit,
    val onExpand: (Float) -> Unit,
    val onShrink: (Float) -> Unit,
    val onBorder: (Float) -> Unit,
    val onFeather: (Float) -> Unit,
    val onBeginFeather: () -> Boolean,
    val onFinishFeather: (Boolean) -> Unit,
    val onFill: () -> Unit,
    val onDelete: () -> Unit,
    val onDeleteOutside: () -> Unit,
    val onCopy: () -> Unit,
    val onCut: () -> Unit,
    val onTransform: () -> Unit,
    val onStroke: (Float, app.inkloom.engine.v5.selection.SelectionStrokePlacement, Int, Float) -> Boolean,
    val onSelectAll: () -> Unit,
    val onClipboardCopy: () -> Unit,
    val onPaste: () -> Unit,
    val onPasteAtView: () -> Unit,
    val onColorRange: (Float, Boolean) -> Boolean,
    val onSaveLoad: () -> Unit,
    val onQuickMask: () -> Unit,
    val onColorFill: () -> Unit,
    val onDone: () -> Unit,
    val onDeselect: () -> Unit,
    /** CSP's Crop: the canvas fitted to the selection. */
    val onCrop: () -> Unit = {},
    /** CSP's New tone: a tone layer masked to the selection. */
    val onNewTone: () -> Unit = {},
)

/** The launcher's buttons as the user arranged them, and the commands any of them may run. */
internal class SelectionLauncherLayoutInput(
    val settings: app.inkloom.settings.AppSettings,
    val onSettings: (app.inkloom.settings.AppSettings) -> Unit,
    val registry: CommandRegistry,
) {
    val items: List<String> get() = app.inkloom.settings.SelectionLauncherLayout.decode(settings.selectionLauncherItems)
    fun change(items: List<String>) =
        onSettings(settings.copy(selectionLauncherItems = app.inkloom.settings.SelectionLauncherLayout.encode(items)))
}

/**
 * CSP's selection launcher: the bar of what to do with the selection, shown while something is
 * selected whatever the current tool (and, with the selection tool, its menu and exit). How to
 * select (sub tools, mode, tolerance) lives in the tool's pop-up and the context bar. It can be
 * dragged anywhere; by default it sits above the context bar ([bottomClearance]).
 */
@Composable
internal fun SelectionStudioPanel(
    hasSelection: Boolean,
    selectionTool: Boolean,
    actions: SelectionLauncherActions,
    colorFill: Boolean,
    quickMask: Boolean,
    colorRangeTarget: Int,
    featherPixels: Float,
    strokeColor: Int,
    strokeOpacity: Float,
    positionX: Float,
    positionY: Float,
    onPosition: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    bottomClearance: Dp = 0.dp,
    layout: SelectionLauncherLayoutInput? = null,
) {
    var strokeOpen by remember { mutableStateOf(false) }
    var colorRangeOpen by remember { mutableStateOf(false) }
    var convertOpen by remember { mutableStateOf(false) }
    val handwriting = LocalEditorBridge.current
    if (convertOpen && handwriting != null) HandwritingToTextDialog(handwriting, LocalUiLanguage.current) { convertOpen = false }
    if (strokeOpen) SelectionStrokeDialog(strokeColor, strokeOpacity, LocalUiLanguage.current,
        onApply = { width, placement, color, opacity -> if (actions.onStroke(width, placement, color, opacity)) strokeOpen = false },
        onDismiss = { strokeOpen = false })
    if (colorRangeOpen) ColorRangeDialog(colorRangeTarget, actions.onColorRange) { colorRangeOpen = false }
    // The Color range command opens the same dialog as the menu item.
    if (SelectionLauncherRequests.pending == SelectionLauncherPopup.COLOR_RANGE) SideEffect { SelectionLauncherRequests.take(); colorRangeOpen = true }
    val studioDescription = tr("Selection studio", "选区面板")
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current.density
        var measuredWidth by remember { mutableFloatStateOf(480f) }
        var measuredHeight by remember { mutableFloatStateOf(48f) }
        val containerWidth = maxWidth.value
        val containerHeight = maxHeight.value
        var dragX by remember(positionX) { mutableFloatStateOf(positionX) }
        var dragY by remember(positionY) { mutableFloatStateOf(positionY) }
        val desiredX = if (dragX >= 0f) dragX else (containerWidth - measuredWidth) / 2f
        val desiredY = if (dragY >= 0f) dragY else containerHeight - measuredHeight - 4f - bottomClearance.value
        val bounded = FloatingToolbarPlacement.clamp(desiredX, desiredY, containerWidth, containerHeight, false, measuredWidth, measuredHeight)
        Surface(Modifier.offset { IntOffset((bounded.xDp * density).roundToInt(), (bounded.yDp * density).roundToInt()) }
            .widthIn(max = minOf(640.dp, maxWidth)).onGloballyPositioned {
                measuredWidth = it.size.width / density; measuredHeight = it.size.height / density
            }.semantics { contentDescription = studioDescription }, shape = RoundedCornerShape(12.dp), color = Paper, shadowElevation = 3.dp) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(InkloomIcons.Grip, tr("Move selection studio", "移动选区面板"),
                    Modifier.size(30.dp).padding(4.dp).pointerInput(containerWidth, containerHeight, measuredWidth, measuredHeight) {
                        detectDragGestures(onDragStart = { dragX = bounded.xDp; dragY = bounded.yDp },
                            onDragEnd = { onPosition(dragX, dragY) }, onDragCancel = { dragX = bounded.xDp; dragY = bounded.yDp }) { change, delta ->
                            change.consume()
                            val next = FloatingToolbarPlacement.clamp(dragX + delta.x / density, dragY + delta.y / density,
                                containerWidth, containerHeight, false, measuredWidth, measuredHeight)
                            dragX = next.xDp; dragY = next.yDp
                        }
                    }, tint = MutedInk)
                // In a narrow window the actions scroll; the menu and the exit stay in view.
                if (hasSelection) Row(Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    SelectionActions(actions, featherPixels, layout)
                }
                if (hasSelection) SelectionDivider()
                SelectionMoreMenu(hasSelection, quickMask, colorFill, handwriting != null, actions,
                    onStroke = { strokeOpen = true }, onConvert = { convertOpen = true }, onColorRange = { colorRangeOpen = true })
                if (selectionTool) {
                    SelectionBarButton(InkloomIcons.Check, tr("Exit selection tool", "退出选区工具"), actions.onDone)
                    SelectionBarButton(InkloomIcons.Close, tr("Deselect and exit", "取消选区并退出"), actions.onDeselect)
                }
            }
        }
    }
}

/**
 * The launcher's buttons in the user's order. A long press on any of them starts arranging, as CSP's
 * Selection Launcher Settings: drag a button sideways to move it, its cross removes it, + adds one.
 */
@Composable
private fun SelectionActions(actions: SelectionLauncherActions, featherPixels: Float, layout: SelectionLauncherLayoutInput?) {
    var featherMenu by remember { mutableStateOf(false) }
    var modifyMenu by remember { mutableStateOf(false) }
    // The Expand / shrink and Feather commands open the popups of the buttons below.
    val requested = SelectionLauncherRequests.pending
    if (requested == SelectionLauncherPopup.MODIFY || requested == SelectionLauncherPopup.FEATHER) SideEffect {
        SelectionLauncherRequests.take()
        if (requested == SelectionLauncherPopup.MODIFY) modifyMenu = true else featherMenu = actions.onBeginFeather()
    }
    var amount by rememberSaveable { mutableFloatStateOf(8f) }
    // A feather preview still open when the bar goes away (tool change, transform) is cancelled.
    val finishFeather by rememberUpdatedState(actions.onFinishFeather)
    val featherPreviewing by rememberUpdatedState(featherMenu)
    DisposableEffect(Unit) { onDispose { if (featherPreviewing) finishFeather(false) } }
    var arranging by remember { mutableStateOf(false) }
    val saved = layout?.items ?: SelectionLauncherLayout.defaultItems
    var order by remember(saved) { mutableStateOf(saved) }
    val language = LocalUiLanguage.current
    val step = with(LocalDensity.current) { 40.dp.toPx() }
    @Composable fun Item(id: String) {
        val label: String
        val icon: ImageVector
        val run: () -> Unit
        when (id) {
            SelectionLauncherLayout.DESELECT -> { label = tr("Deselect", "取消选择"); icon = InkloomIcons.Deselect; run = actions.onClear }
            SelectionLauncherLayout.INVERT -> { label = tr("Invert", "反选"); icon = InkloomIcons.Flip; run = actions.onInvert }
            SelectionLauncherLayout.EXPAND -> { label = tr("Expand / shrink", "扩大／缩小"); icon = InkloomIcons.Expand; run = { modifyMenu = true } }
            SelectionLauncherLayout.FEATHER -> { label = tr("Feather", "羽化"); icon = InkloomIcons.Drop; run = { featherMenu = actions.onBeginFeather() } }
            SelectionLauncherLayout.FILL -> { label = tr("Fill", "填充"); icon = InkloomIcons.Fill; run = actions.onFill }
            SelectionLauncherLayout.DELETE -> { label = tr("Delete", "删除"); icon = InkloomIcons.Trash; run = actions.onDelete }
            SelectionLauncherLayout.COPY -> { label = tr("Copy to layer", "复制到新图层"); icon = InkloomIcons.Copy; run = actions.onCopy }
            SelectionLauncherLayout.CUT -> { label = tr("Cut to layer", "剪切到新图层"); icon = InkloomIcons.Cut; run = actions.onCut }
            SelectionLauncherLayout.TRANSFORM -> { label = tr("Transform", "变换"); icon = InkloomIcons.Transform; run = actions.onTransform }
            SelectionLauncherLayout.CROP -> { label = tr("Crop", "裁剪"); icon = InkloomIcons.Crop; run = actions.onCrop }
            SelectionLauncherLayout.NEW_TONE -> { label = tr("New tone", "新建网点"); icon = InkloomIcons.Tone; run = actions.onNewTone }
            else -> {
                val spec = layout?.let { CommandCatalog.find(id, it.settings.autoActions) } ?: return
                label = commandLabel(spec, layout.settings, language); icon = commandIcon(spec); run = { layout.registry.run(id) }
            }
        }
        val latestOrder by rememberUpdatedState(order)
        Box {
            SelectionStudioAction(icon, label, onLongClick = if (layout != null && !arranging) ({ arranging = true }) else null,
                modifier = if (!arranging) Modifier else Modifier.pointerInput(id) {
                    var travel = 0f
                    detectHorizontalDragGestures(onDragEnd = { layout?.change(latestOrder) }) { change, delta ->
                        change.consume(); travel += delta
                        val index = latestOrder.indexOf(id)
                        val target = when { travel > step -> index + 1; travel < -step -> index - 1; else -> index }
                        if (target != index && target in latestOrder.indices) {
                            order = SelectionLauncherLayout.move(latestOrder, index, target)
                            travel -= if (target > index) step else -step
                        }
                    }
                }, onClick = if (arranging) ({}) else run)
            val removeLabel = "${tr("Remove", "移除")} $label"
            if (arranging) Box(Modifier.align(Alignment.TopEnd).size(16.dp).clip(RoundedCornerShape(8.dp)).background(Paper)
                .clickable { order = SelectionLauncherLayout.remove(order, id); layout?.change(order) }
                .semantics { contentDescription = removeLabel }, contentAlignment = Alignment.Center) {
                Icon(InkloomIcons.Close, null, Modifier.size(12.dp), tint = MutedInk)
            }
        }
    }
    order.forEach { id -> key(id) { Item(id) } }
    if (arranging && layout != null) {
        var addMenu by remember { mutableStateOf(false) }
        var picking by remember { mutableStateOf(false) }
        Box {
            SelectionBarButton(InkloomIcons.Plus, tr("Add", "添加")) { addMenu = true }
            DropdownMenu(addMenu, { addMenu = false }, shape = RoundedCornerShape(10.dp)) {
                SelectionLauncherLayout.launcherItems.filterNot { it in order }.forEach { id ->
                    StudioMenuItem(text = { Text(launcherItemLabel(id)) }, onClick = {
                        addMenu = false; order = SelectionLauncherLayout.add(order, id); layout.change(order)
                    })
                }
                StudioMenuItem(text = { Text(tr("Command…", "命令…")) }, onClick = { addMenu = false; picking = true })
            }
        }
        if (picking) CommandPickerDialog(layout.settings, exclude = order.toSet(), onDismiss = { picking = false }, onPick = { id ->
            picking = false
            if (id != null) { order = SelectionLauncherLayout.add(order, id); layout.change(order) }
        })
        SelectionBarButton(InkloomIcons.Check, tr("Done", "完成")) { arranging = false }
    }
    if (modifyMenu) Box {
        DropdownMenu(modifyMenu, { modifyMenu = false }, shape = RoundedCornerShape(10.dp)) {
            Column(Modifier.width(260.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
                PropertyBar(tr("Amount", "调整量"), amount, 1f..128f, { amount = it }, {}, { "${it.roundToInt()} px" },
                    modifier = Modifier.semantics { contentDescription = "Selection modify amount" })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { actions.onShrink(amount) }) { Text(tr("Shrink", "缩小")) }
                    TextButton(onClick = { actions.onExpand(amount) }) { Text(tr("Expand", "扩大")) }
                    TextButton(onClick = { actions.onBorder(amount); modifyMenu = false }) { Text(tr("Border", "边界")) }
                }
            }
        }
    }
    if (featherMenu) Box {
        DropdownMenu(featherMenu, { actions.onFinishFeather(false); featherMenu = false }, shape = RoundedCornerShape(10.dp)) {
            Column(Modifier.width(260.dp).padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
                PropertyBar(tr("Feather", "羽化"), featherPixels.coerceIn(0f, 128f), 0f..128f, actions.onFeather, {}, { "${it.roundToInt()} px" },
                    modifier = Modifier.semantics { contentDescription = "Selection feather radius" })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { actions.onFinishFeather(false); featherMenu = false }) { Text(tr("Cancel feather", "取消羽化")) }
                    TextButton(onClick = { actions.onFinishFeather(true); featherMenu = false }) { Text(tr("Apply feather", "应用羽化")) }
                }
            }
        }
    }
}

@Composable
private fun launcherItemLabel(id: String): String = when (id) {
    SelectionLauncherLayout.DESELECT -> tr("Deselect", "取消选择")
    SelectionLauncherLayout.INVERT -> tr("Invert", "反选")
    SelectionLauncherLayout.EXPAND -> tr("Expand / shrink", "扩大／缩小")
    SelectionLauncherLayout.FEATHER -> tr("Feather", "羽化")
    SelectionLauncherLayout.FILL -> tr("Fill", "填充")
    SelectionLauncherLayout.DELETE -> tr("Delete", "删除")
    SelectionLauncherLayout.COPY -> tr("Copy to layer", "复制到新图层")
    SelectionLauncherLayout.CUT -> tr("Cut to layer", "剪切到新图层")
    SelectionLauncherLayout.TRANSFORM -> tr("Transform", "变换")
    SelectionLauncherLayout.CROP -> tr("Crop", "裁剪")
    SelectionLauncherLayout.NEW_TONE -> tr("New tone", "新建网点")
    else -> id
}

/** Everything else about selections, in one menu. */
@Composable
private fun SelectionMoreMenu(hasSelection: Boolean, quickMask: Boolean, colorFill: Boolean, canConvert: Boolean, actions: SelectionLauncherActions,
                              onStroke: () -> Unit, onConvert: () -> Unit, onColorRange: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun run(action: () -> Unit) { open = false; action() }
    Box {
        SelectionBarButton(InkloomIcons.More, tr("Selection actions", "选区操作")) { open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            if (hasSelection) {
                StudioMenuItem(text = { Text(tr("Stroke selection…", "选区描边…")) }, onClick = { run(onStroke) })
                StudioMenuItem(text = { Text(tr("Clear outside selection", "删除选区外内容")) }, onClick = { run(actions.onDeleteOutside) })
                if (canConvert) StudioMenuItem(text = { Text(tr("Convert to text…", "转换为文字…")) }, onClick = { run(onConvert) })
                StudioMenuItem(text = { Text(tr("Copy to clipboard", "复制到剪贴板")) }, onClick = { run(actions.onClipboardCopy) })
                HorizontalDivider()
            }
            StudioMenuItem(text = { Text(tr("Select all", "全部选择")) }, onClick = { run(actions.onSelectAll) })
            StudioMenuItem(text = { Text(tr("Color range…", "色域选择…")) }, onClick = { run(onColorRange) })
            StudioMenuItem(text = { Text(tr("Paste", "粘贴")) }, onClick = { run(actions.onPaste) })
            StudioMenuItem(text = { Text(tr("Paste to shown position", "粘贴至显示位置")) }, onClick = { run(actions.onPasteAtView) })
            StudioMenuItem(text = { Text(tr("Save & Load", "保存与载入")) }, onClick = { run(actions.onSaveLoad) })
            HorizontalDivider()
            StudioMenuItem(text = { Text(tr("Quick mask", "快速蒙版")) }, trailingIcon = { if (quickMask) Icon(InkloomIcons.Check, null) }, onClick = { run(actions.onQuickMask) })
            StudioMenuItem(text = { Text(tr("Fill new selections", "新选区自动填色")) }, trailingIcon = { if (colorFill) Icon(InkloomIcons.Check, null) },
                onClick = { run(actions.onColorFill) })
        }
    }
}

/** Selects every pixel near the main colour: tolerance and whether transparency counts. */
@Composable
private fun ColorRangeDialog(target: Int, onSelect: (Float, Boolean) -> Boolean, onDismiss: () -> Unit) {
    var tolerance by rememberSaveable { mutableFloatStateOf(.18f) }
    var alpha by rememberSaveable { mutableStateOf(false) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Color range", "色域选择")) },
        text = { Column(Modifier.dialogContentWidth(320.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(Color(target)))
            PropertyBar(tr("Tolerance", "容差"), tolerance, 0f..1f, { tolerance = it }, {}, { "${(it * 100).roundToInt()}%" })
            PropertySwitch(tr("Include transparency", "包含透明度差异"), alpha, { alpha = it })
        } },
        confirmButton = { TextButton(onClick = { if (onSelect(tolerance, alpha)) onDismiss() }) { Text(tr("Select", "选择")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}

@Composable
private fun SelectionDivider() = VerticalDivider(Modifier.height(24.dp).padding(horizontal = 3.dp), color = OutlineSoft)

/** Photoshop's combine-mode pictures: two overlapping squares, the result filled. */
@Composable
internal fun SelectionModeGlyph(mode: SelectionMode, tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
        val unit = size.minDimension
        val first = androidx.compose.ui.graphics.Path().apply { addRect(androidx.compose.ui.geometry.Rect(unit * .08f, unit * .08f, unit * .64f, unit * .64f)) }
        val second = androidx.compose.ui.graphics.Path().apply { addRect(androidx.compose.ui.geometry.Rect(unit * .36f, unit * .36f, unit * .92f, unit * .92f)) }
        val filled = when (mode) {
            SelectionMode.REPLACE -> first
            SelectionMode.ADD -> androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Union, first, second)
            SelectionMode.SUBTRACT -> androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, first, second)
            SelectionMode.INTERSECT -> androidx.compose.ui.graphics.Path.combine(androidx.compose.ui.graphics.PathOperation.Intersect, first, second)
        }
        drawPath(filled, tint.copy(alpha = .55f))
        val outline = Stroke(width = 1.4.dp.toPx())
        drawPath(first, tint, style = outline)
        if (mode != SelectionMode.REPLACE) drawPath(second, tint, style = outline)
    }
}

/** An action of the launcher: an icon, named on hover and for accessibility; [onLongClick] starts arranging. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SelectionStudioAction(icon: ImageVector, label: String, modifier: Modifier = Modifier,
                                  onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    // No ripple: a second pressed ripple looked like the command ran twice.
    HoverTooltip(label, longPressShows = onLongClick == null) {
        Box(modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
            .combinedClickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
                onLongClick = onLongClick, onClick = onClick)
            .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = Ink)
        }
    }
}

@Composable
private fun SelectionBarButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    HoverTooltip(description) {
        IconButton(onClick = onClick, modifier = Modifier.size(40.dp).semantics { contentDescription = description }) {
            Icon(icon, null, Modifier.size(18.dp), tint = Ink)
        }
    }
}
