package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.document.LayerCopyName
import app.inkloom.settings.CanvasAutoScroll
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FingerSwipe
import app.inkloom.settings.CursorShape
import app.inkloom.settings.CursorToolType
import app.inkloom.settings.SmallCursorDisplay
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import java.util.Locale
import kotlin.math.roundToInt

/** [color] at [opacity] (0..1). */
internal fun guideColor(color: Long, opacity: Float): Int =
    (color.toInt() and 0x00FFFFFF) or ((opacity.coerceIn(0f, 1f) * 255).toInt() shl 24)

/** Preferences > Tool > Movement before a drag starts, in screen pixels: a shorter press is a tap. */
internal fun dragStartSlopPx(): Float = ActiveCanvasPreferences.value.tool.dragStartPx.coerceIn(1, 50).toFloat()

/** The preferences the canvas last took in, for code outside composition (layer creation and duplication). */
internal object ActiveCanvasPreferences {
    @Volatile var value: CanvasPreferences = CanvasPreferences()
}

/** The decoded preferences, for palettes, the Navigator and checkerboards; provided at the app root. */
internal val LocalCanvasPreferences = staticCompositionLocalOf { CanvasPreferences() }

/**
 * CSP's Disable palette operation with finger or mouse: finger and mouse input never reaches the
 * palette's contents; the pen still works them.
 */
internal fun Modifier.ignoringFingers(enabled: Boolean): Modifier = if (!enabled) this else pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes
                .filter { it.type == PointerType.Touch || it.type == PointerType.Mouse }
                .forEach { it.consume() }
        }
    }
}

/** CSP's Preferences > Canvas (Transparent, Scale list, Angle step), Cursor and Tool (Auto-scroll, Handle size). */
internal fun LazyListScope.canvasPreferenceItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val language = settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    item { Text(tr("CANVAS", "画布"), color = MutedInk, fontSize = 12.sp) }
    item {
        // Transparent: the checkerboard's two colours.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Transparent", "透明部分"), Modifier.weight(1f), fontSize = 13.sp)
            val first = tr("Color 1", "颜色 1")
            val second = tr("Color 2", "颜色 2")
            Box(Modifier.semantics { contentDescription = first }) {
                BrushColorPicker(preferences.checkerColor1.toInt(), { change(preferences.copy(checkerColor1 = it.toLong() and 0xffffffffL)) }, square = true)
            }
            Box(Modifier.semantics { contentDescription = second }) {
                BrushColorPicker(preferences.checkerColor2.toInt(), { change(preferences.copy(checkerColor2 = it.toLong() and 0xffffffffL)) }, square = true)
            }
        }
    }
    item { ScaleListRow(preferences, language, ::change) }
    item {
        PropertyBar(tr("Angle step", "角度步长"), preferences.angleStep, 1f..90f, { change(preferences.copy(angleStep = it.roundToInt().toFloat())) }, {},
            { "${it.roundToInt()}°" }, step = 1f)
    }
    printSizeDetailItem(settings, onChange, android.content.res.Resources.getSystem().displayMetrics.xdpi)
    item { Text(tr("CURSOR", "光标"), color = MutedInk, fontSize = 12.sp) }
    CursorToolType.entries.forEach { type ->
        item {
            val shapes = cursorShapes(type)
            PropertyChoice(cursorTypeLabel(type, language), shapes.map { cursorShapeLabel(it, language) }, shapes.indexOf(preferences.cursor(type)), onSelect = { index ->
                change(preferences.copy(cursors = preferences.cursors + (type to shapes[index])))
            })
        }
    }
    item {
        val displays = SmallCursorDisplay.entries
        PropertyChoice(tr("When the brush cursor is small", "笔刷光标较小时"), displays.map {
            when (it) { SmallCursorDisplay.NONE -> tr("None", "无"); SmallCursorDisplay.DOT -> tr("Dot", "点"); SmallCursorDisplay.LINE -> tr("Line", "线") }
        }, displays.indexOf(preferences.smallCursor), onSelect = { index -> change(preferences.copy(smallCursor = displays[index])) })
    }
    if (preferences.smallCursor != SmallCursorDisplay.NONE) item {
        PropertyBar(tr("Smaller than", "小于"), preferences.smallCursorBelowDp, 1f..32f, { change(preferences.copy(smallCursorBelowDp = it.roundToInt().toFloat())) }, {},
            { "${it.roundToInt()} dp" }, step = 1f)
    }
    item { Text(tr("TOOL", "工具"), color = MutedInk, fontSize = 12.sp) }
    item {
        val options = CanvasAutoScroll.entries
        PropertyChoice(tr("Auto-scroll at edge of canvas", "画布边缘自动滚动"), options.map {
            when (it) { CanvasAutoScroll.NONE -> tr("None", "无"); CanvasAutoScroll.DRAG -> tr("Drag", "拖动") }
        }, options.indexOf(preferences.autoScroll), onSelect = { change(preferences.copy(autoScroll = options[it])) })
    }
    item {
        PropertyBar(tr("Handle size", "控制点大小"), preferences.handleSizeDp, 3f..20f, { change(preferences.copy(handleSizeDp = it.roundToInt().toFloat())) }, {},
            { "${it.roundToInt()} dp" }, step = 1f)
    }
    toolDetailItems(settings, onChange)
}

/** CSP's Preferences > Layer/Frame: Name of copies and Through for new layer folders. */
internal fun LazyListScope.layerPreferenceItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    item { Text(tr("LAYER", "图层"), color = MutedInk, fontSize = 12.sp) }
    item {
        val options = LayerCopyName.entries
        PropertyChoice(tr("Name of copies", "副本名称"), options.map {
            when (it) { LayerCopyName.COPY -> tr("Name Copy", "名称 Copy"); LayerCopyName.NUMBER -> tr("Name 2", "名称 2"); LayerCopyName.NONE -> tr("None", "无") }
        }, options.indexOf(preferences.copyName), onSelect = { change(preferences.copy(copyName = options[it])) })
    }
    item {
        PropertyBar(tr("Selection layer opacity", "选区图层不透明度"), preferences.selectionLayerOpacity * 100f, 0f..100f,
            { change(preferences.copy(selectionLayerOpacity = it.roundToInt() / 100f)) }, {}, { "${it.roundToInt()}%" }, step = 1f)
    }
    item {
        PropertyChoice(tr("How to scale down screentones", "缩小网点的方式"), listOf(tr("Show Tone", "显示网点"), tr("Show gray", "显示灰色")),
            if (preferences.toneScaleDownGray) 1 else 0, onSelect = { change(preferences.copy(toneScaleDownGray = it == 1)) })
    }
    item { SettingSwitch(tr("Use Through blending mode for new layer folders", "新建图层文件夹使用穿透混合模式"), preferences.throughNewFolders) {
        change(preferences.copy(throughNewFolders = it)) } }
    layerDetailItems(settings, onChange)
}

/**
 * CSP's Preferences > Touch gestures: two-finger swipe, pinch and rotation each on or off, what a
 * one-finger swipe does while drawing with a finger, and palettes that ignore fingers.
 */
internal fun LazyListScope.touchGestureItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    if (settings.fingerDrawing) item {
        StudioSegmented(listOf(tr("Same tool as pen", "与笔相同的工具"), tr("Different tool", "与笔不同的工具")), preferences.fingerSwipe.ordinal,
            { change(preferences.copy(fingerSwipe = FingerSwipe.entries[it])) }, label = tr("Single swipe", "单指滑动"))
    }
    if (settings.fingerDrawing && preferences.fingerSwipe == FingerSwipe.HAND) item {
        val tools = app.inkloom.settings.FingerTool.entries
        PropertyChoice(tr("Finger", "手指"), listOf(tr("Hand", "抓手"), tr("Zoom", "缩放"), tr("Rotate", "旋转"), tr("Eyedropper", "吸管")),
            tools.indexOf(preferences.fingerTool), { change(preferences.copy(fingerTool = tools[it])) })
    }
    item { SettingSwitch(tr("Two-finger swipe", "双指滑动"), preferences.twoFingerSwipe) { change(preferences.copy(twoFingerSwipe = it)) } }
    item { SettingSwitch(tr("Two-finger pinch", "双指捏合"), preferences.twoFingerPinch) { change(preferences.copy(twoFingerPinch = it)) } }
    item { SettingSwitch(tr("Two-finger rotation", "双指旋转"), settings.twoFingerRotation) { onChange(settings.copy(twoFingerRotation = it)) } }
    item { SettingSwitch(tr("Disable palette operation with finger or mouse", "禁止用手指或鼠标操作面板"), preferences.paletteIgnoresFingers) {
        change(preferences.copy(paletteIgnoresFingers = it)) } }
}

/** CSP's Preferences > Animation. */
/** CSP's display colours: crop marks, inner border, safety margin, layer mask, vector paths and rulers. */
internal fun LazyListScope.displayColorItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    item { Text(tr("DISPLAY COLORS", "显示颜色"), color = MutedInk, fontSize = 12.sp) }
    listOf<Triple<String, Long, (Long) -> CanvasPreferences>>(
        Triple(tr("Crop marks", "裁切标记"), preferences.cropMarkColor) { preferences.copy(cropMarkColor = it) },
        Triple(tr("Inner border", "基本边框"), preferences.innerBorderColor) { preferences.copy(innerBorderColor = it) },
        Triple(tr("Safety margin", "安全边距"), preferences.safetyMarginColor) { preferences.copy(safetyMarginColor = it) },
        Triple(tr("Layer mask", "图层蒙版"), preferences.maskColor) { preferences.copy(maskColor = it) },
        Triple(tr("Vector path", "矢量路径"), preferences.vectorPathColor) { preferences.copy(vectorPathColor = it) },
        Triple(tr("Ruler", "尺规"), preferences.rulerColor) { preferences.copy(rulerColor = it) },
    ).forEach { (label, color, set) ->
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.weight(1f), fontSize = 13.sp)
                BrushColorPicker(color.toInt(), { change(set(it.toLong() and 0xffffffffL)) }, square = true)
            }
        }
    }
}

internal fun LazyListScope.animationPreferenceItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    val animation = preferences.animation
    fun change(next: app.inkloom.settings.AnimationPreferences) = onChange(settings.copy(canvasPreferences = preferences.copy(animation = next).encode()))
    item { Text(tr("ANIMATION", "动画"), color = MutedInk, fontSize = 12.sp) }
    item { SettingSwitch(tr("Add cel to frame when adding layer", "添加图层时在帧中添加赛璐"), animation.addCelWhenAddingLayer) { change(animation.copy(addCelWhenAddingLayer = it)) } }
    item { SettingSwitch(tr("Remove cel when deleting/moving layer", "删除/移动图层时移除赛璐"), animation.removeCelWhenDeletingLayer) { change(animation.copy(removeCelWhenDeletingLayer = it)) } }
    item { SettingSwitch(tr("Automatically extend clip length", "自动延长片段长度"), animation.autoExtendClip) { change(animation.copy(autoExtendClip = it)) } }
    item { SettingSwitch(tr("Link clip operations with track labels", "片段操作与轨道标签联动"), animation.linkTrackLabels) { change(animation.copy(linkTrackLabels = it)) } }
    item {
        PropertyBar(tr("Light table opacity", "透写台不透明度"), animation.lightTableOpacity * 100f, 5f..100f,
            { change(animation.copy(lightTableOpacity = it.roundToInt() / 100f)) }, {}, { "${it.roundToInt()}%" }, step = 1f)
    }
    item {
        val modes = app.inkloom.document.AnimationColorMode.entries
        PropertyChoice(tr("Light table color mode", "透写台颜色模式"), listOf(tr("Color", "彩色"), tr("Half color", "半彩色"), tr("Monochrome", "单色")),
            modes.indexOf(animation.lightTableColorMode), onSelect = { change(animation.copy(lightTableColorMode = modes[it])) })
    }
    item {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Light table layer color", "透写台图层颜色"), Modifier.weight(1f), fontSize = 13.sp)
            BrushColorPicker(animation.lightTableColor.toInt(), { change(animation.copy(lightTableColor = it.toLong() and 0xffffffffL)) }, square = true)
        }
    }
    item {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Light table sub color", "透写台辅助色"), Modifier.weight(1f), fontSize = 13.sp)
            BrushColorPicker(animation.lightTableSubColor.toInt(), { change(animation.copy(lightTableSubColor = it.toLong() and 0xffffffffL)) }, square = true)
        }
    }
    item {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Camera path color", "摄像机路径颜色"), Modifier.weight(1f), fontSize = 13.sp)
            BrushColorPicker(animation.cameraPathColor.toInt(), { change(animation.copy(cameraPathColor = it.toLong() and 0xffffffffL)) }, square = true)
        }
    }
    item {
        PropertyBar(tr("Camera path opacity", "摄像机路径不透明度"), animation.cameraPathOpacity * 100f, 0f..100f,
            { change(animation.copy(cameraPathOpacity = it.roundToInt() / 100f)) }, {}, { "${it.roundToInt()}%" }, step = 1f)
    }
    animationDetailItems(settings, onChange)
}

/** Performance's Undo interval between actions, beside Undo steps. */
internal fun LazyListScope.rulerPreferenceItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    item { Text(tr("RULER", "尺规"), color = MutedInk, fontSize = 12.sp) }
    item {
        SettingSwitch(tr("Perspective: redecide at start point", "透视尺规：返回起点时重新判断方向"), preferences.perspectiveRedecide) {
            onChange(settings.copy(canvasPreferences = preferences.copy(perspectiveRedecide = it).encode()))
        }
    }
    rulerDetailItems(settings, onChange)
    // Ruler/Unit > Unit: Unit of length and Text unit.
    item {
        StudioSegmented(listOf("px", "mm"), if (preferences.lengthUnit == DisplayUnits.MM) 1 else 0,
            { onChange(settings.copy(canvasPreferences = preferences.copy(lengthUnit = if (it == 1) DisplayUnits.MM else "px").encode())) },
            label = tr("Unit of length", "长度单位"))
    }
    item {
        StudioSegmented(listOf("pt", "Q"), if (preferences.textUnit == DisplayUnits.Q) 1 else 0,
            { onChange(settings.copy(canvasPreferences = preferences.copy(textUnit = if (it == 1) DisplayUnits.Q else "pt").encode())) },
            label = tr("Text unit", "文字单位"))
    }
}

/** Interface > Color > Adjust density: left for more contrast, right for brighter. */
internal fun LazyListScope.interfaceDensityItem(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    item {
        PropertyBar(settings.language.text("Adjust density", "调整浓度"), preferences.interfaceDensity, -1f..1f,
            { onChange(settings.copy(canvasPreferences = preferences.copy(interfaceDensity = (it * 20f).roundToInt() / 20f).encode())) }, {},
            { (it * 100f).roundToInt().toString() }, step = .05f)
    }
}

internal fun LazyListScope.undoIntervalItem(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    item {
        PropertyBar(settings.language.text("Undo interval between actions", "撤销的操作间隔"), preferences.undoIntervalSeconds, 0f..5f,
            { onChange(settings.copy(canvasPreferences = preferences.copy(undoIntervalSeconds = (it * 10f).roundToInt() / 10f).encode())) }, {},
            { String.format(Locale.ROOT, "%.1f s", it) }, step = .1f)
    }
}

/** The Scale list: each scale a chip whose cross removes it, and a field to add one. */
@Composable
private fun ScaleListRow(preferences: CanvasPreferences, language: UiLanguage, onChange: (CanvasPreferences) -> Unit) {
    fun format(value: Float) = if (value == value.roundToInt().toFloat()) "${value.roundToInt()}%" else String.format(Locale.ROOT, "%.2f%%", value)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(language.text("Scale list", "缩放比例列表"), fontSize = 12.sp, modifier = Modifier.width(96.dp))
        preferences.scaleList.forEach { scale ->
            StudioFilterChip(selected = false, onClick = {}, label = { Text(format(scale), fontSize = 11.sp) },
                trailingIcon = {
                    if (preferences.scaleList.size > 2) IconButton({ onChange(preferences.copy(scaleList = preferences.scaleList - scale)) }, Modifier.size(20.dp)) {
                        Icon(InkloomIcons.Close, language.text("Remove ${format(scale)}", "移除 ${format(scale)}"), Modifier.size(14.dp))
                    }
                })
        }
        BoxedNumberField("", language.text("Add scale", "添加比例"), Modifier.width(64.dp)) { text ->
            text.replace(',', '.').removeSuffix("%").trim().toFloatOrNull()?.takeIf { it.isFinite() && it in 1f..6400f }?.let { added ->
                onChange(preferences.copy(scaleList = (preferences.scaleList + added).distinct().sorted()))
            }
        }
    }
}

/** The shapes a tool type offers: the brush outline for brush-like tools, the tool glyph for the others. */
private fun cursorShapes(type: CursorToolType): List<CursorShape> = when (type) {
    CursorToolType.BRUSH, CursorToolType.PEN, CursorToolType.ERASER, CursorToolType.CORRECT_LINE ->
        listOf(CursorShape.BRUSH_SIZE, CursorShape.SIGHT, CursorShape.DOT, CursorShape.NONE)
    CursorToolType.FIGURE, CursorToolType.FILL, CursorToolType.VIEW -> listOf(CursorShape.TOOL, CursorShape.SIGHT, CursorShape.DOT, CursorShape.NONE)
}

private fun cursorShapeLabel(shape: CursorShape, language: UiLanguage): String = when (shape) {
    CursorShape.TOOL -> language.text("Standard", "标准")
    CursorShape.BRUSH_SIZE -> language.text("Brush size", "笔刷尺寸")
    CursorShape.SIGHT -> language.text("Sight", "十字准星")
    CursorShape.DOT -> language.text("Single pixel dot", "单像素点")
    CursorShape.NONE -> language.text("None", "无")
}

private fun cursorTypeLabel(type: CursorToolType, language: UiLanguage): String = when (type) {
    CursorToolType.BRUSH -> language.text("Brush tools", "画笔类工具")
    CursorToolType.PEN -> language.text("Pen tools", "钢笔类工具")
    CursorToolType.ERASER -> language.text("Eraser", "橡皮擦")
    CursorToolType.FIGURE -> language.text("Figure tools", "图形类工具")
    CursorToolType.FILL -> language.text("Fill tools", "填充类工具")
    CursorToolType.VIEW -> language.text("View tools", "视图类工具")
    CursorToolType.CORRECT_LINE -> language.text("Correct line", "线条修正")
}
