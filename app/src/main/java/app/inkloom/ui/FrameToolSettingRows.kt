package app.inkloom.ui

import app.inkloom.document.FrameDivision
import app.inkloom.document.FrameGutterKeep
import app.inkloom.document.FrameToolMode
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.FrameCutShape
import app.inkloom.settings.FrameInsert
import app.inkloom.settings.FrameRasterColor
import app.inkloom.settings.FrameToolExtras
import app.inkloom.settings.StrokeInputTool
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt
import app.inkloom.settings.ToolPropertyPins as Ids

private val CREATE_MODES = setOf(FrameToolMode.RECTANGLE, FrameToolMode.ROUGH_RECTANGLE, FrameToolMode.ELLIPSE, FrameToolMode.POLYLINE, FrameToolMode.PEN)

/** The frame border tools' Tool property as CSP lists it: Create frame for the frame tools, Cut border for the dividing ones. */
internal fun frameSettings(input: ToolSettingsInput): List<ToolSetting> {
    val mode = input.settings.frameToolMode
    val language = input.language
    val e = CanvasPreferences.decode(input.settings.canvasPreferences).frameTool.normalized()
    fun set(next: FrameToolExtras) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(frameTool = next.normalized()).encode()) }
    val rows = mutableListOf<ToolSetting>()
    when (mode) {
        in CREATE_MODES -> rows += createRows(e, language, ::set)
        FrameToolMode.DIVIDE, FrameToolMode.CUT -> rows += cutRows(input, e, language, ::set)
        FrameToolMode.EDIT -> rows += keepRow(input, language)
        else -> Unit
    }
    rows += commandSetting("frame.commands", listOf(
        language.text("New…", "新建…") to { input.onFrameAction(FrameAction.CREATE) },
        language.text("Divide…", "等分…") to { input.onFrameAction(FrameAction.DIVIDE_EQUALLY) },
        language.text("Combine", "合并") to { input.onFrameAction(FrameAction.COMBINE) },
        language.text("Delete", "删除") to { input.onFrameAction(FrameAction.DELETE_SELECTED) },
    ))
    rows += figureInputSettings(FigureInputTool.FRAME, input, when (mode) {
        FrameToolMode.RECTANGLE, FrameToolMode.ROUGH_RECTANGLE, FrameToolMode.ELLIPSE -> setOf(FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT, FigureInputRow.ADJUST_ANGLE)
        FrameToolMode.POLYLINE -> setOf(FigureInputRow.LINE_SNAP)
        else -> emptySet()
    })
    if (mode == FrameToolMode.PEN) rows += strokeInputSettings(StrokeInputTool.FRAME_PEN, input)
    return rows
}

/** CSP's Create frame: Draw border and its Brush size, How to add, Raster layer and its expression colour, Fill inside the frame. */
private fun createRows(e: FrameToolExtras, language: UiLanguage, set: (FrameToolExtras) -> Unit): List<ToolSetting> {
    val rows = mutableListOf(switchSetting("frame.drawBorder", language.text("Draw border", "描绘框线"), e.drawBorder) { set(e.copy(drawBorder = it)) })
    if (e.drawBorder) rows += pixelSetting("frame.borderWidth", language.text("Brush size", "笔刷尺寸"), e.borderWidth, .5f..FrameToolExtras.MAX_WIDTH) {
        set(e.copy(borderWidth = it))
    }
    val inserts = FrameInsert.entries
    rows += choiceSetting("frame.insert", language.text("How to add", "追加方法"), inserts.map {
        when (it) {
            FrameInsert.NEW_FOLDER -> language.text("Create a new folder", "新建文件夹")
            FrameInsert.SELECTED_FOLDER -> language.text("Add to selected folder", "添加到所选文件夹")
        }
    }, inserts.indexOf(e.insert)) { set(e.copy(insert = inserts[it])) }
    rows += switchSetting("frame.rasterLayer", language.text("Raster layer", "栅格图层"), e.rasterLayer) { set(e.copy(rasterLayer = it)) }
    if (e.rasterLayer) {
        val colors = FrameRasterColor.entries
        rows += choiceSetting("frame.rasterColor", language.text("Expression color", "表现色"), colors.map {
            when (it) {
                FrameRasterColor.COLOR -> language.text("Color", "彩色")
                FrameRasterColor.GRAY -> language.text("Gray", "灰色")
                FrameRasterColor.MONOCHROME -> language.text("Monochrome", "黑白")
            }
        }, colors.indexOf(e.rasterColor)) { set(e.copy(rasterColor = colors[it])) }
    }
    rows += switchSetting("frame.fillLayer", language.text("Fill inside the frame", "填充分格内部"), e.fillLayer) { set(e.copy(fillLayer = it)) }
    return rows
}

/** CSP's Cut border: Shape of division, Snap angle, Dividing method, Space of frame border in Preferences and the gutters. */
private fun cutRows(input: ToolSettingsInput, e: FrameToolExtras, language: UiLanguage, set: (FrameToolExtras) -> Unit): List<ToolSetting> {
    val s = input.settings
    val shapes = FrameCutShape.entries
    val rows = mutableListOf(choiceSetting("frame.cutShape", language.text("Shape of division", "分割形状"), shapes.map {
        when (it) {
            FrameCutShape.STRAIGHT -> language.text("Straight line", "直线")
            FrameCutShape.POLYLINE -> language.text("Polyline", "折线")
            FrameCutShape.SPLINE -> language.text("Spline", "样条")
        }
    }, shapes.indexOf(e.cutShape)) { set(e.copy(cutShape = shapes[it])) })
    rows += switchSetting("frame.cutSnapAngle", language.text("Snap angle", "吸附角度"), e.cutSnapAngle) { set(e.copy(cutSnapAngle = it)) }
    if (e.cutSnapAngle) rows += barSetting("frame.cutAngleStep", language.text("Step", "步进"),
        ToolSettingValue(e.cutAngleStep, 1f..90f, { "${it.roundToInt()}°" }, { set(e.copy(cutAngleStep = it.roundToInt().toFloat())) }))
    val divisions = FrameDivision.entries
    val folderTool = s.frameToolMode == FrameToolMode.CUT
    rows += choiceSetting("frame.division", language.text("Dividing method", "分割方法"), divisions.map {
        when (it) {
            FrameDivision.FOLDERS_DUPLICATE -> language.text("Divide frame folder and duplicate inside layer", "分割分格文件夹并复制内部图层")
            FrameDivision.FOLDERS_EMPTY -> language.text("Divide frame folder and create empty folder", "分割分格文件夹并新建空文件夹")
            FrameDivision.BORDER_ONLY -> language.text("Divide not folder but frame border", "仅分割框线，不分割文件夹")
        }
    }, divisions.indexOf(if (folderTool) e.folderDivision else s.frameDivision)) { i ->
        if (folderTool) set(e.copy(folderDivision = divisions[i])) else input.change { copy(frameDivision = divisions[i]) }
    }
    rows += switchSetting("frame.preferenceGap", language.text("Space of frame border in Preferences", "使用环境设置的分格间隔"), e.usePreferenceGap) {
        set(e.copy(usePreferenceGap = it))
    }
    if (e.usePreferenceGap) return rows
    rows += if (e.cutShape == FrameCutShape.STRAIGHT) listOf(
        barSetting(Ids.FRAME_GUTTER_Y, language.text("Horizontal gutter", "上下间隔"),
            ToolSettingValue(s.frameVerticalGutter.coerceIn(0f, 300f), 0f..300f, { it.roundToInt().toString() }, { input.change { copy(frameVerticalGutter = it) } })),
        barSetting(Ids.FRAME_GUTTER_X, language.text("Vertical gutter", "左右间隔"),
            ToolSettingValue(s.frameHorizontalGutter.coerceIn(0f, 300f), 0f..300f, { it.roundToInt().toString() }, { input.change { copy(frameHorizontalGutter = it) } })),
    ) else listOf(pixelSetting("frame.cutGap", language.text("Gap", "间隔"), e.cutGap, 0f..FrameToolExtras.MAX_GAP) { set(e.copy(cutGap = it)) })
    return rows
}

/** The Object tool's Keep gutters aligned, for editing frames with the frame tool. */
private fun keepRow(input: ToolSettingsInput, language: UiLanguage): ToolSetting =
    choiceSetting("frame.keepGutters", language.text("Keep gutters aligned", "保持间隔对齐"), FrameGutterKeep.entries.map {
        when (it) {
            FrameGutterKeep.NONE -> language.text("None", "无")
            FrameGutterKeep.HORIZONTAL_ADJACENT -> language.text("Horizontal & adjacent", "水平与相邻")
            FrameGutterKeep.ALL -> language.text("All", "全部")
        }
    }, input.settings.frameGutterKeep.ordinal) { input.change { copy(frameGutterKeep = FrameGutterKeep.entries[it]) } }
