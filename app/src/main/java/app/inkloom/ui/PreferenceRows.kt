package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.CommandPreferences
import app.inkloom.settings.DisplayPreferences
import app.inkloom.settings.ToolPreferences
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import kotlin.math.roundToInt

/** Rows for the Preferences pages that live in [CanvasPreferences.tool], [CanvasPreferences.command], [CanvasPreferences.display] and [CanvasPreferences.file]. */
private class PreferenceRows(val settings: AppSettings, val onChange: (AppSettings) -> Unit) {
    val preferences = CanvasPreferences.decode(settings.canvasPreferences)
    fun tr(en: String, zh: String) = settings.language.text(en, zh)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    fun tool(next: ToolPreferences) = change(preferences.copy(tool = next))
    fun command(next: CommandPreferences) = change(preferences.copy(command = next))
    fun display(next: DisplayPreferences) = change(preferences.copy(display = next))
}

private fun LazyListScope.header(text: String) = item { Text(text, color = MutedInk, fontSize = 12.sp) }

private fun LazyListScope.percent(label: String, value: Float, set: (Float) -> Unit) = item {
    PropertyBar(label, value * 100f, 0f..100f, { set(it.roundToInt() / 100f) }, {}, { "${it.roundToInt()}%" }, step = 1f)
}

private fun LazyListScope.colorRow(label: String, color: Long, set: (Long) -> Unit) = item {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp)
        BrushColorPicker(color.toInt(), { set(it.toLong() and 0xffffffffL) }, square = true)
    }
}

/** Preferences > Tool, the rows after Auto-scroll and Handle size. */
internal fun LazyListScope.toolDetailItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val rows = PreferenceRows(settings, onChange)
    val tool = rows.preferences.tool
    item { SettingSwitch(rows.tr("Hold a shortcut key to switch tools temporarily", "按住快捷键临时切换工具"), tool.temporarySwitch) { rows.tool(tool.copy(temporarySwitch = it)) } }
    if (tool.temporarySwitch) item {
        PropertyBar(rows.tr("Key-press length", "按键时长"), tool.temporaryMillis.toFloat(), 100f..2000f,
            { rows.tool(tool.copy(temporaryMillis = (it / 50f).roundToInt() * 50)) }, {}, { "${it.roundToInt()} ms" }, step = 50f)
    }
    item {
        PropertyBar(rows.tr("Movement before a drag starts", "开始拖动前的移动量"), tool.dragStartPx.toFloat(), 1f..50f,
            { rows.tool(tool.copy(dragStartPx = it.roundToInt())) }, {}, { "${it.roundToInt()}" }, step = 1f)
    }
    item { SettingSwitch(rows.tr("Brush size drag starts from the current size", "拖动改变笔刷尺寸时从当前尺寸开始"), tool.sizeDragFromCurrent) { rows.tool(tool.copy(sizeDragFromCurrent = it)) } }
    item { SettingSwitch(rows.tr("Show brush size at the canvas centre", "在画布中央显示笔刷尺寸"), tool.sizeShapeAtCenter) { rows.tool(tool.copy(sizeShapeAtCenter = it)) } }
    item { SettingSwitch(rows.tr("Preview Shift straight lines", "预览 Shift 直线"), tool.shiftLinePreview) { rows.tool(tool.copy(shiftLinePreview = it)) } }
    item {
        val modes = app.inkloom.settings.FigureGuidelines.entries
        PropertyChoice(rows.tr("Figure tool guidelines", "图形工具参考线"), listOf(rows.tr("Line preview", "线条预览"), rows.tr("Simple view", "简易显示"),
            rows.tr("Line preview & control points", "线条预览和控制点"), rows.tr("Simple view & control points", "简易显示和控制点")),
            modes.indexOf(tool.figureGuidelines), { rows.tool(tool.copy(figureGuidelines = modes[it])) })
    }
    item { SettingSwitch(rows.tr("Confirm figure by double tap", "双击确定图形"), tool.figureDoubleTapConfirm) { rows.tool(tool.copy(figureDoubleTapConfirm = it)) } }
    item { SettingSwitch(rows.tr("Transparent paints white on locked layers", "锁定透明像素时透明色画为白色"), tool.lockedTransparentWhite) { rows.tool(tool.copy(lockedTransparentWhite = it)) } }
    item { SettingSwitch(rows.tr("Eraser works on layers with locked transparent pixels", "锁定透明像素时橡皮仍然有效"), tool.eraseLockedTransparent) { rows.tool(tool.copy(eraseLockedTransparent = it)) } }
    item { SettingSwitch(rows.tr("Lower pressure at line ends with finger or mouse", "用手指或鼠标绘制时降低线条首尾笔压"), tool.fingerPressureTaper) { rows.tool(tool.copy(fingerPressureTaper = it)) } }
}

/** Preferences > Command. */
internal fun LazyListScope.commandDetailItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val rows = PreferenceRows(settings, onChange)
    val command = rows.preferences.command
    header(rows.tr("COMMAND", "命令"))
    item { SettingSwitch(rows.tr("Transform only raster, vector, selection layers and masks", "变形仅处理栅格、矢量、选区图层和蒙版"), command.transformPixelLayersOnly) {
        rows.command(command.copy(transformPixelLayersOnly = it)) } }
    item { SettingSwitch(rows.tr("Confirm transform by double tap", "双击确定变形"), command.transformDoubleTapConfirm) { rows.command(command.copy(transformDoubleTapConfirm = it)) } }
    item {
        PropertyChoice(rows.tr("Paste SVG code", "粘贴 SVG 代码"), listOf(rows.tr("Vector lines", "矢量线"), rows.tr("Image", "图像")),
            if (command.svgAsVectorLines) 0 else 1, { rows.command(command.copy(svgAsVectorLines = it == 0)) })
    }
}

/** Preferences > Layer/Frame: the vector centre line and the mask area. */
internal fun LazyListScope.layerDetailItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val rows = PreferenceRows(settings, onChange)
    val display = rows.preferences.display
    percent(rows.tr("Vector centre line opacity", "矢量中心线不透明度"), display.vectorPathOpacity) { rows.display(display.copy(vectorPathOpacity = it)) }
    percent(rows.tr("Mask area opacity", "蒙版范围不透明度"), display.maskOpacity) { rows.display(display.copy(maskOpacity = it)) }
    item { SettingSwitch(rows.tr("Show mask area when a mask is created", "创建蒙版时显示蒙版范围"), display.showMaskOnCreate) { rows.display(display.copy(showMaskOnCreate = it)) } }
    pixels(rows.tr("Vertical gutter", "左右间隔"), display.frameGutterLeftRight) { rows.display(display.copy(frameGutterLeftRight = it)) }
    pixels(rows.tr("Horizontal gutter", "上下间隔"), display.frameGutterTopBottom) { rows.display(display.copy(frameGutterTopBottom = it)) }
}

private fun LazyListScope.pixels(label: String, value: Float, set: (Float) -> Unit) = item {
    PropertyBar(label, value, 0f..500f, { set(it.roundToInt().toFloat()) }, {}, { "${it.roundToInt()} px" }, step = 1f)
}

/** Preferences > Animation > 2D camera. */
internal fun LazyListScope.animationDetailItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val rows = PreferenceRows(settings, onChange)
    val display = rows.preferences.display
    colorRow(rows.tr("2D camera color", "2D 摄像机颜色"), display.cameraColor) { rows.display(display.copy(cameraColor = it)) }
    percent(rows.tr("2D camera opacity", "2D 摄像机不透明度"), display.cameraOpacity) { rows.display(display.copy(cameraOpacity = it)) }
    val animation = rows.preferences.animation
    val menu = animation.menu
    fun menu(next: app.inkloom.settings.AnimationMenuPreferences) = rows.change(rows.preferences.copy(animation = animation.copy(menu = next)))
    item {
        val methods = app.inkloom.settings.CelPasteMethod.entries
        PropertyChoice(rows.tr("How to paste to cels", "粘贴到赛璐的方法"), listOf(rows.tr("Paste to selected layer", "粘贴到所选图层"), rows.tr("Paste to new layer", "粘贴到新图层")),
            methods.indexOf(menu.pasteToCel), { menu(menu.copy(pasteToCel = methods[it])) })
    }
    item {
        val targets = app.inkloom.settings.CameraPathTarget.entries
        PropertyChoice(rows.tr("Camera path: show these layers", "摄像机路径：显示的图层"), listOf(rows.tr("Editing layers", "编辑中的图层"), rows.tr("2D camera", "2D 摄像机")),
            targets.indexOf(menu.pathTarget), { menu(menu.copy(pathTarget = targets[it])) })
    }
    item { SettingSwitch(rows.tr("Display in different colors", "以不同颜色显示"), menu.pathDifferentColors) { menu(menu.copy(pathDifferentColors = it)) } }
    if (menu.pathDifferentColors) {
        colorRow(rows.tr("First color", "开始颜色"), menu.pathFirstColor) { menu(menu.copy(pathFirstColor = it)) }
        colorRow(rows.tr("Final color", "结束颜色"), menu.pathFinalColor) { menu(menu.copy(pathFinalColor = it)) }
    }
    item { SettingSwitch(rows.tr("Show lines", "显示线条"), menu.pathLines) { menu(menu.copy(pathLines = it)) } }
    colorRow(rows.tr("Borders of all layers", "所有图层的边框"), menu.borderColor) { menu(menu.copy(borderColor = it)) }
    percent(rows.tr("Borders of all layers opacity", "所有图层的边框不透明度"), menu.borderOpacity) { menu(menu.copy(borderOpacity = it)) }
}

/** Preferences > Ruler/Unit colours (the snapping ruler, crop mark and safety margin colours are under Display colors). */
internal fun LazyListScope.rulerDetailItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val rows = PreferenceRows(settings, onChange)
    val display = rows.preferences.display
    colorRow(rows.tr("Non-snapping ruler", "不吸附的尺规"), display.nonSnappingRulerColor) { rows.display(display.copy(nonSnappingRulerColor = it)) }
    colorRow(rows.tr("Grid", "网格"), display.gridColor) { rows.display(display.copy(gridColor = it)) }
    colorRow(rows.tr("Grid division", "网格分割线"), display.gridDivisionColor) { rows.display(display.copy(gridDivisionColor = it)) }
    percent(rows.tr("Ruler / grid / crop mark opacity", "尺规/网格/裁切标记不透明度"), display.rulerOpacity) { rows.display(display.copy(rulerOpacity = it)) }
}

/** Preferences > Canvas > Display resolution, for View > Print size. */
internal fun LazyListScope.printSizeDetailItem(settings: AppSettings, onChange: (AppSettings) -> Unit, screenDpi: Float) {
    val rows = PreferenceRows(settings, onChange)
    val display = rows.preferences.display
    item {
        val shown = display.printSizeDpi.takeIf { it > 0f } ?: screenDpi
        PropertyBar(rows.tr("Display resolution", "显示分辨率"), shown.coerceIn(72f, 600f), 72f..600f,
            { rows.display(display.copy(printSizeDpi = it.roundToInt().toFloat())) }, {}, { "${it.roundToInt()} dpi" }, step = 1f)
    }
}

/** Preferences > File. */
internal fun LazyListScope.fileDetailItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val rows = PreferenceRows(settings, onChange)
    val file = rows.preferences.file
    header(rows.tr("FILE", "文件"))
    item {
        val levels = listOf(1, 6, 9)
        PropertyChoice(rows.tr("PNG compression", "PNG 压缩"), listOf(rows.tr("Low", "低"), rows.tr("Medium", "中"), rows.tr("High", "高")),
            levels.indexOf(file.pngCompressionLevel).coerceAtLeast(0), { rows.change(rows.preferences.copy(file = file.copy(pngCompressionLevel = levels[it]))) })
    }
}
