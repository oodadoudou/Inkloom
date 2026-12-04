package app.inkloom.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.FrameDivision
import app.inkloom.document.RulerToolMode
import app.inkloom.document.ShapeKind
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.FillTargetMode
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import java.util.Locale
import kotlin.math.roundToInt

/** What a tool's settings read and change: the app settings plus the editor's live values and commands. */
internal class ToolSettingsInput(
    val settings: AppSettings,
    val onSettings: (AppSettings) -> Unit,
    val brushSize: Float = 12f,
    val onBrushSize: (Float) -> Unit = {},
    val brushOpacity: Float = 1f,
    val onBrushOpacity: (Float) -> Unit = {},
    val pixelSizes: Boolean = false,
    val pictureFile: Boolean = false,
    val shapeKind: ShapeKind = ShapeKind.RECTANGLE,
    val onShapeKind: (ShapeKind) -> Unit = {},
    val onRulerCommand: (RulerCommand) -> Unit = {},
    val onFrameAction: (FrameAction) -> Unit = {},
    val cloneBrush: Boolean = false,
    val onCloneCommand: (CloneCommand) -> Unit = {},
    val onSelectionMode: (app.inkloom.settings.SelectionMode) -> Unit = { onSettings(settings.copy(selectionMode = it)) },
    val gradient: GradientSettingsInput? = null,
    /** The selected text object, which the Text tool's settings change too. */
    val selectedText: app.inkloom.document.PageElement.Text? = null,
    val onSelectedText: (app.inkloom.document.PageElement.Text) -> Unit = {},
    /** The Select layer sub tool is on: its options replace the tool's. */
    val layerPick: Boolean = false,
) {
    val language: UiLanguage get() = settings.language
    fun change(update: AppSettings.() -> AppSettings) = onSettings(settings.update())
}

/** Every setting [tool] offers now, for its current sub tool, in palette order. */
internal fun toolSettings(tool: EditorTool, input: ToolSettingsInput): List<ToolSetting> =
    if (ViewToolSelection.current == app.inkloom.settings.ViewToolKind.MOVE_LAYER) moveLayerSettings(input)
    else if (input.layerPick) selectLayerSettings(input)
    else toolOwnSettings(tool, input) + rulerSnapSetting(tool, input)

/** Move layer's Tool property, as CSP's: Keep original image. */
private fun moveLayerSettings(input: ToolSettingsInput): List<ToolSetting> {
    val preferences = app.inkloom.settings.CanvasPreferences.decode(input.settings.canvasPreferences)
    val language = input.language
    fun change(next: app.inkloom.settings.CanvasPreferences) = input.change { copy(canvasPreferences = next.encode()) }
    val targets = app.inkloom.settings.MoveLayerTarget.entries
    val result = mutableListOf(choiceSetting("moveLayer.target", language.text("Target", "移动对象"),
        listOf(language.text("Layer", "图层"), language.text("Tone", "网点"), language.text("Grid", "网格")),
        targets.indexOf(preferences.moveLayerTarget)) { change(preferences.copy(moveLayerTarget = targets[it])) })
    if (preferences.moveLayerTarget == app.inkloom.settings.MoveLayerTarget.LAYER) {
        result += switchSetting("moveLayer.underPen", language.text("Move the object under the pen", "移动笔下的对象"), preferences.moveLayerUnderPen) { on ->
            change(preferences.copy(moveLayerUnderPen = on)) }
        result += switchSetting("moveLayer.keepOriginal", language.text("Keep original image", "保留原图"), preferences.moveLayerKeepOriginal) { on ->
            change(preferences.copy(moveLayerKeepOriginal = on)) }
    }
    return result
}

/** CSP's Enable snapping (Correction), or Fill's and Auto select's Snap to symmetry ruler, for the tools that have one. */
private fun rulerSnapSetting(tool: EditorTool, input: ToolSettingsInput): List<ToolSetting> {
    // Pen and eraser sub tools keep Enable snapping in their own settings.
    if (tool == EditorTool.PEN || tool == EditorTool.ERASER) return emptyList()
    val s = input.settings
    val target = app.inkloom.settings.ToolRulerSnapping.target(tool, s.selectionShape, s.fillSubTool) ?: return emptyList()
    val symmetryOnly = target == app.inkloom.settings.RulerSnapTool.FILL_SYMMETRY || target == app.inkloom.settings.RulerSnapTool.AUTO_SELECT_SYMMETRY
    val label = if (symmetryOnly) input.language.text("Snap to symmetry ruler", "吸附到对称尺规") else input.language.text("Enable snapping", "启用吸附")
    return listOf(switchSetting("ruler.snap.${target.name.lowercase()}", label, app.inkloom.settings.ToolRulerSnapping.enabled(s.toolRulerSnapping, target)) { on ->
        input.change { copy(toolRulerSnapping = app.inkloom.settings.ToolRulerSnapping.with(toolRulerSnapping, target, on)) }
    })
}

private fun toolOwnSettings(tool: EditorTool, input: ToolSettingsInput): List<ToolSetting> = when (tool) {
    EditorTool.FILL -> listOf(opacitySetting(input)) + fillSettings(input) + referenceSettings(input)
    EditorTool.SELECT -> selectionToolSettings(input) + referenceSettings(input)
    EditorTool.TEXT -> textToolSettings(input)
    EditorTool.RULER -> rulerSettings(input)
    EditorTool.GRADIENT -> input.gradient?.let { listOf(opacitySetting(input)) + gradientToolSettings(input, it) }.orEmpty()
    EditorTool.EYEDROPPER -> eyedropperSettings(input)
    EditorTool.PEN -> if (input.pixelSizes) pixelPenSettings(input) else emptyList()
    EditorTool.CORRECT_LINE -> correctLineSettings(input)
    EditorTool.FRAME -> if (input.settings.balloonTool.tool != null) balloonSettings(input) else frameSettings(input)
    EditorTool.SHAPE -> shapeSettings(input)
    EditorTool.LIQUIFY -> listOf(sizeSetting(input)) + liquifySettings(input)
    EditorTool.HIGHLIGHTER, EditorTool.SMUDGE -> listOf(sizeSetting(input), opacitySetting(input)) + cloneSettings(input)
    EditorTool.LASER -> listOf(barSetting(Ids.SIZE, input.language.text("Pointer size", "指示大小"),
        ToolSettingValue(input.brushSize.coerceIn(1f, 500f), 1f..500f, { "${it.roundToInt()} px" }, input.onBrushSize)))
    else -> emptyList()
}

/** A 0..1 setting shown as a percent. */
internal fun percentSetting(id: String, label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) =
    barSetting(id, label, ToolSettingValue(value.coerceIn(range), range, { "${(it * 100).roundToInt()}%" }, onValue))

/** A whole-pixel setting. */
internal fun pixelSetting(id: String, label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit) =
    barSetting(id, label, ToolSettingValue(value.coerceIn(range), range, { "${it.roundToInt()} px" }, { onValue(it.roundToInt().toFloat()) }))

internal fun sizeSetting(input: ToolSettingsInput): ToolSetting {
    val label = input.language.text("Size", "大小")
    val range = if (input.pixelSizes) ContextBarPixelSizes else ContextBarSizes
    val value = if (input.pixelSizes) ToolSettingValue(input.brushSize.coerceIn(range), range, { "${it.roundToInt()} px" }, { input.onBrushSize(kotlin.math.round(it)) })
        else ToolSettingValue(input.brushSize.coerceIn(range), range, ::brushSizeLabel, input.onBrushSize,
            { ValueBarMath.sqrtFraction(it, ContextBarSizes) }, { ValueBarMath.sqrtValue(it, ContextBarSizes) })
    return barSetting(Ids.SIZE, label, value)
}

internal fun opacitySetting(input: ToolSettingsInput): ToolSetting = barSetting(Ids.OPACITY, input.language.text("Opacity", "不透明度"),
    ToolSettingValue((input.brushOpacity * 100f).coerceIn(5f, 100f), 5f..100f, { "${it.roundToInt()}%" }, { input.onBrushOpacity(it / 100f) }))

internal fun fillTargetLabel(mode: FillTargetMode, language: UiLanguage): String = when (mode) {
    FillTargetMode.TOUCHED_COLOR -> language.text("Touched color", "触点颜色")
    FillTargetMode.TRANSPARENT_ONLY -> language.text("Transparent area", "透明区域")
    FillTargetMode.SPECIFIED_COLOR -> language.text("Specified color", "指定颜色")
}

/** Which layers the fill and auto-select tools leave out of what they read (CSP's Reference category). */
private fun referenceSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    return listOf(
        switchSetting("ref.draft", language.text("Exclude draft layers", "排除草稿图层"), s.excludeDraftLayersFromReference) { input.change { copy(excludeDraftLayersFromReference = it) } },
        switchSetting("ref.locked", language.text("Exclude locked layers", "排除锁定图层"), s.excludeLockedLayersFromReference) { input.change { copy(excludeLockedLayersFromReference = it) } },
        switchSetting("ref.editing", language.text("Exclude editing layer", "排除编辑中的图层"), s.excludeActiveLayerFromReference) { input.change { copy(excludeActiveLayerFromReference = it) } },
        switchSetting("ref.paper", language.text("Exclude paper", "排除纸张"), s.excludePaperFromReference) { input.change { copy(excludePaperFromReference = it) } },
        switchSetting("ref.background", language.text("Exclude imported page background", "排除导入的页面背景"), s.excludeImportedBackgroundFromReference) {
            input.change { copy(excludeImportedBackgroundFromReference = it) }
        },
        switchSetting("ref.text", language.text("Exclude text", "排除文字"), s.excludeTextFromReference) { input.change { copy(excludeTextFromReference = it) } },
    )
}

/** The pen on pixel pages: the pencil, ordered dither (with its coverage), a spray, or a brush made from the selection. */
private fun pixelPenSettings(input: ToolSettingsInput): List<ToolSetting> {
    val language = input.language
    val look = app.inkloom.settings.CanvasPreferences.decode(input.settings.canvasPreferences)
    fun change(next: app.inkloom.settings.CanvasPreferences) = input.change { copy(canvasPreferences = next.encode()) }
    val modes = app.inkloom.settings.PixelBrushMode.entries
    val rows = mutableListOf(choiceSetting("pixel.brush", language.text("Brush", "笔刷"),
        listOf(language.text("Pencil", "铅笔"), language.text("Dither", "抖动"), language.text("Spray", "喷枪"), language.text("From selection", "来自选区")),
        modes.indexOf(look.pixelBrush)) { change(look.copy(pixelBrush = modes[it])) })
    if (look.pixelBrush == app.inkloom.settings.PixelBrushMode.DITHER) {
        val levels = app.inkloom.pixel.DitherLevel.entries
        rows += choiceSetting("pixel.dither", language.text("Dither", "抖动"), listOf("25%", "50%", "75%"),
            levels.indexOfFirst { it.name == look.pixelDither }.coerceAtLeast(0)) { change(look.copy(pixelDither = levels[it].name)) }
    }
    return rows
}

private fun eyedropperSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val preferences = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences)
    fun change(next: app.inkloom.settings.CanvasPreferences) = input.change { copy(canvasPreferences = next.encode()) }
    val result = mutableListOf<ToolSetting>()
    if (s.eyedropperReferenceTarget == ReferenceTarget.ALL_VISIBLE) result += switchSetting(Ids.EYEDROPPER_PAPER, input.language.text("Include paper", "包含纸张"), s.eyedropperIncludePaper) {
        input.change { copy(eyedropperIncludePaper = it) }
    }
    // CSP's Average color with its range in image pixels.
    result += switchSetting("eyedropper.average", input.language.text("Average color", "平均色"), preferences.eyedropperAverage) { on ->
        change(preferences.copy(eyedropperAverage = on)) }
    if (preferences.eyedropperAverage) result += barSetting("eyedropper.range", input.language.text("Range", "范围"),
        ToolSettingValue(preferences.eyedropperRange.toFloat(), 2f..50f, { "${it.roundToInt()} px" }, { change(preferences.copy(eyedropperRange = it.roundToInt())) }))
    // CSP's exclusions when referring to several layers, and Show color picker circle.
    val e = preferences.eyedropper
    if (s.eyedropperReferenceTarget != ReferenceTarget.ACTIVE_LAYER) result += listOf(
        switchSetting("eyedropper.excludeDraft", input.language.text("Exclude draft layers", "排除草稿图层"), e.excludeDraft) { change(preferences.copy(eyedropper = e.copy(excludeDraft = it))) },
        switchSetting("eyedropper.excludeLocked", input.language.text("Exclude locked layers", "排除锁定图层"), e.excludeLocked) { change(preferences.copy(eyedropper = e.copy(excludeLocked = it))) },
    )
    result += switchSetting("eyedropper.ring", input.language.text("Show color picker circle", "显示取色圆环"), e.ring) { change(preferences.copy(eyedropper = e.copy(ring = it))) }
    return result
}

private fun rulerSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val result = mutableListOf(switchSetting(Ids.RULER_SNAP, language.text("Snap to rulers", "吸附到尺规"), s.snapToRulers) { input.change { copy(snapToRulers = it) } })
    if (s.rulerToolMode == RulerToolMode.POLYGON) result += barSetting(Ids.RULER_SIDES, language.text("Sides", "边数"),
        ToolSettingValue(s.rulerPolygonSides.toFloat(), 3f..32f, { it.roundToInt().toString() }, { input.change { copy(rulerPolygonSides = it.roundToInt()) } }))
    result += figureInputSettings(app.inkloom.settings.FigureInputTool.RULER, input, when (s.rulerToolMode) {
        RulerToolMode.RECTANGLE, RulerToolMode.ELLIPSE, RulerToolMode.POLYGON -> setOfNotNull(FigureInputRow.CORNERS.takeIf { s.rulerToolMode != RulerToolMode.ELLIPSE }, FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT, FigureInputRow.ADJUST_ANGLE)
        RulerToolMode.STRAIGHT -> setOf(FigureInputRow.LINE_SNAP)
        RulerToolMode.CURVE, RulerToolMode.POLYLINE -> setOf(FigureInputRow.CLOSE_LINE, FigureInputRow.LINE_SNAP)
        else -> emptySet()
    })
    if (s.rulerToolMode == RulerToolMode.PEN) result += strokeInputSettings(app.inkloom.settings.StrokeInputTool.RULER_PEN, input)
    result += rulerCreateRows(input)
    if (s.rulerToolMode == RulerToolMode.CURVE || s.rulerToolMode == RulerToolMode.POLYLINE) result += commandSetting("ruler.finish", listOf(
        language.text("Finish", "完成") to { input.onRulerCommand(RulerCommand.FINISH) },
        language.text("Cancel", "取消") to { input.onRulerCommand(RulerCommand.CANCEL) },
    ))
    if (s.rulerToolMode == RulerToolMode.PERSPECTIVE) {
        val processes = app.inkloom.document.PerspectiveProcess.entries
        result += choiceSetting("ruler.perspectiveProcess", language.text("Content of process", "处理内容"), processes.map { perspectiveProcessLabel(it, language) },
            processes.indexOf(s.perspectiveProcess)) { input.change { copy(perspectiveProcess = processes[it]) } }
    }
    if (s.rulerToolMode == RulerToolMode.EDIT) result += commandSetting("ruler.delete", listOf(
        language.text("Delete ruler", "删除尺规") to { input.onRulerCommand(RulerCommand.DELETE) }))
    return result
}

private fun frameSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val divisions = FrameDivision.entries
    return listOf(
        barSetting(Ids.FRAME_GUTTER_X, language.text("Left–right gutter", "左右间隔"),
            ToolSettingValue(s.frameHorizontalGutter.coerceIn(0f, 300f), 0f..300f, { it.roundToInt().toString() }, { input.change { copy(frameHorizontalGutter = it) } })),
        barSetting(Ids.FRAME_GUTTER_Y, language.text("Top–bottom gutter", "上下间隔"),
            ToolSettingValue(s.frameVerticalGutter.coerceIn(0f, 300f), 0f..300f, { it.roundToInt().toString() }, { input.change { copy(frameVerticalGutter = it) } })),
        choiceSetting("frame.division", language.text("Dividing", "分割方式"), divisions.map {
            when (it) {
                FrameDivision.BORDER_ONLY -> language.text("Border only", "仅框线")
                FrameDivision.FOLDERS_EMPTY -> language.text("New folders", "新建文件夹")
                FrameDivision.FOLDERS_DUPLICATE -> language.text("Folders with copies", "复制图层")
            }
        }, divisions.indexOf(s.frameDivision)) { input.change { copy(frameDivision = divisions[it]) } },
        choiceSetting("frame.keepGutters", language.text("Keep gutters aligned", "保持间隔对齐"), app.inkloom.document.FrameGutterKeep.entries.map {
            when (it) {
                app.inkloom.document.FrameGutterKeep.NONE -> language.text("None", "无")
                app.inkloom.document.FrameGutterKeep.HORIZONTAL_ADJACENT -> language.text("Horizontal & adjacent", "水平与相邻")
                app.inkloom.document.FrameGutterKeep.ALL -> language.text("All", "全部")
            }
        }, s.frameGutterKeep.ordinal) { input.change { copy(frameGutterKeep = app.inkloom.document.FrameGutterKeep.entries[it]) } },
        commandSetting("frame.commands", listOf(
            language.text("New…", "新建…") to { input.onFrameAction(FrameAction.CREATE) },
            language.text("Divide…", "等分…") to { input.onFrameAction(FrameAction.DIVIDE_EQUALLY) },
            language.text("Combine", "合并") to { input.onFrameAction(FrameAction.COMBINE) },
            language.text("Delete", "删除") to { input.onFrameAction(FrameAction.DELETE_SELECTED) },
        )),
    ) + figureInputSettings(app.inkloom.settings.FigureInputTool.FRAME, input, when (s.frameToolMode) {
        app.inkloom.document.FrameToolMode.RECTANGLE, app.inkloom.document.FrameToolMode.ELLIPSE -> setOf(FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT)
        app.inkloom.document.FrameToolMode.POLYLINE -> setOf(FigureInputRow.LINE_SNAP)
        else -> emptySet()
    }) + (if (s.frameToolMode == app.inkloom.document.FrameToolMode.PEN || s.frameToolMode == app.inkloom.document.FrameToolMode.CUT)
        strokeInputSettings(app.inkloom.settings.StrokeInputTool.FRAME_PEN, input) else emptyList())
}

private fun liquifySettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    return listOf(
        percentSetting(Ids.LIQUIFY_FORCE, language.text("Force", "力度"), s.liquifyStrengthScale, 0f..2f) { input.change { copy(liquifyStrengthScale = it) } },
        percentSetting("liquify.distortion", language.text("Distortion", "畸变"), s.liquifyDistortion, 0f..1f) { input.change { copy(liquifyDistortion = it) } },
        percentSetting("liquify.momentum", language.text("Momentum", "惯性"), s.liquifyMomentum, 0f..1f) { input.change { copy(liquifyMomentum = it) } },
    )
}

private fun cloneSettings(input: ToolSettingsInput): List<ToolSetting> {
    if (!input.cloneBrush) return emptyList()
    val language = input.language
    return listOf(
        switchSetting("clone.aligned", language.text("Aligned", "对齐"), input.settings.cloneAligned) { input.change { copy(cloneAligned = it) } },
        commandSetting("clone.source", listOf(
            language.text("Choose source", "选择复制源") to { input.onCloneCommand(CloneCommand.PICK_SOURCE) },
            language.text("Clear source", "清除复制源") to { input.onCloneCommand(CloneCommand.CLEAR_SOURCE) },
        )),
    )
}

/** A blending mode as a choice row. */
internal fun blendSetting(id: String, mode: app.inkloom.brushpresetv5.BrushBlendMode, language: UiLanguage,
                          onMode: (app.inkloom.brushpresetv5.BrushBlendMode) -> Unit): ToolSetting {
    val modes = app.inkloom.brushpresetv5.BrushBlendMode.entries
    return choiceSetting(id, language.text("Blending mode", "合成模式"), modes.map { it.localizedLabel(language) }, modes.indexOf(mode)) { onMode(modes[it]) }
}

/** A colour as a boxed swatch beside its label; a tap opens the colour picker. */
internal fun colorSetting(id: String, label: String, color: Int, language: UiLanguage, onColor: (Int) -> Unit): ToolSetting =
    ToolSetting(id, label) { modifier ->
        var picking by remember { mutableStateOf(false) }
        val shape = RoundedCornerShape(8.dp)
        Row(modifier.fillMaxWidth().height(32.dp).clip(shape).clickable(role = Role.Button) { picking = true }
            .semantics(mergeDescendants = true) { contentDescription = label }, verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = Ink, fontSize = 12.sp)
            Box(Modifier.size(28.dp).clip(shape).background(Color(color)).border(1.dp, OutlineSoft, shape))
        }
        if (picking) StandardColorPickerDialog(color, language, onConfirm = { onColor(it); picking = false }, onDismiss = { picking = false })
    }

/** Commands that act once (finish, delete, divide), as small boxed buttons; always shown. */
internal fun commandSetting(id: String, commands: List<Pair<String, () -> Unit>>): ToolSetting =
    ToolSetting(id, commands.joinToString(" · ") { it.first }, pinnable = false) { modifier ->
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            commands.forEach { (label, run) -> CommandChip(label, run, Modifier.weight(1f)) }
        }
    }

@androidx.compose.runtime.Composable
private fun CommandChip(label: String, onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.height(32.dp).clip(shape).background(app.inkloom.ui.theme.Field).border(1.dp, OutlineSoft, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, color = Ink, fontSize = 12.sp, maxLines = 1)
    }
}

/** A size or edge in page units, as typed. */
internal fun pageUnitLabel(value: Float): String = String.format(Locale.ROOT, if (value < 10f) "%.1f" else "%.0f", value)

internal fun perspectiveProcessLabel(process: app.inkloom.document.PerspectiveProcess, language: app.inkloom.settings.UiLanguage): String = when (process) {
    app.inkloom.document.PerspectiveProcess.ADD_VANISHING_POINT -> language.text("Add vanishing point", "添加消失点")
    app.inkloom.document.PerspectiveProcess.DELETE_VANISHING_POINT -> language.text("Delete vanishing point", "删除消失点")
    app.inkloom.document.PerspectiveProcess.ADD_GUIDE -> language.text("Add guide", "添加引导线")
    app.inkloom.document.PerspectiveProcess.DELETE_GUIDE -> language.text("Delete guide", "删除引导线")
    app.inkloom.document.PerspectiveProcess.FIX_VANISHING_POINT -> language.text("Fix vanishing point", "固定消失点")
    app.inkloom.document.PerspectiveProcess.INFINITIZE -> language.text("Infinitize", "无限远化")
}
