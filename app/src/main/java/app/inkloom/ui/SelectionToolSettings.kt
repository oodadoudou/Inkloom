package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.width
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.RegionSampling
import app.inkloom.settings.SelectionFilter
import app.inkloom.settings.SelectionMode
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** Test tag of a selection mode button in Tool Settings, followed by the mode's name. */
internal const val SelectionModeTagPrefix = "selection-mode-"

/** The selection tools' settings (Selection, Lasso and Reference categories), for the current sub tool. */
internal fun selectionToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val shape = s.selectionShape
    val result = mutableListOf<ToolSetting>()
    if (shape != SelectionShape.OBJECT) result += selectionModeSetting(shownSelectionMode(shape, s.selectionMode), selectionModes(shape), language, input.onSelectionMode) else result += objectToolSettings(input)
    if (shape == SelectionShape.SMART_BORDER) result += percentSetting(Ids.SELECT_TOLERANCE, language.text("Detail", "细节"), s.selectionThreshold, 0f..1f) {
        input.change { copy(selectionThreshold = it) }
    }
    if (shape == SelectionShape.MAGIC_WAND) result += magicWandSamplingSettings(input)
    if (shape == SelectionShape.BRUSH) result += selectionPenSettings(input)
    if (shape == SelectionShape.FREEFORM || shape == SelectionShape.POLYLINE) result += lassoSettings(input)
    if (shape == SelectionShape.RECTANGLE || shape == SelectionShape.ELLIPSE) input.idleTransform?.let { transform ->
        result += transformSettings(input, transform).map(ToolSetting::alwaysShown)
    }
    if (shape == SelectionShape.FREEFORM) result += lassoMagnetSettings(LassoMagnets.selectionTool(input.settings), input)
    // Correction for the lasso and the selection pen.
    if (shape == SelectionShape.FREEFORM) result += strokeInputSettings(app.inkloom.settings.StrokeInputTool.LASSO, input)
    if (shape == SelectionShape.BRUSH) result += strokeInputSettings(app.inkloom.settings.StrokeInputTool.SELECTION_PEN, input, postCorrection = false)
    // Figure, Shape operation and Continuous curve for the marquee and the polyline.
    if (shape == SelectionShape.RECTANGLE || shape == SelectionShape.ELLIPSE) result += figureInputSettings(FigureInputTool.SELECTION_MARQUEE, input,
        setOfNotNull(FigureInputRow.CORNERS.takeIf { shape == SelectionShape.RECTANGLE }, FigureInputRow.FROM_CENTER, FigureInputRow.ASPECT, FigureInputRow.ADJUST_ANGLE))
    if (shape == SelectionShape.POLYLINE) result += figureInputSettings(FigureInputTool.SELECTION_POLYLINE, input,
        setOf(FigureInputRow.CURVE, FigureInputRow.LINE_SNAP), listOf(PolylineCurve.STRAIGHT, PolylineCurve.SPLINE, PolylineCurve.QUADRATIC))
    result += autoSelectSettings(input, shape)
    if (shape in setOf(SelectionShape.SMART_BORDER, SelectionShape.SHRINK)) {
        val targets = ReferenceTarget.entries
        result += choiceSetting("select.reference", language.text("Refer to", "参照"), targets.map { referenceTargetLabel(it, language) },
            targets.indexOf(s.autoSelectReferenceTarget)) { input.change { copy(autoSelectReferenceTarget = targets[it]) } }
    }
    result += percentSetting("select.maskVisibility", language.text("Mask visibility", "蒙版可见度"), s.selectionMaskVisibility, 0f..1f) {
        input.change { copy(selectionMaskVisibility = it) }
    }
    val filters = SelectionFilter.entries
    result += choiceSetting("select.filter", language.text("Select from", "选择范围"), filters.map {
        when (it) {
            SelectionFilter.ALL -> language.text("All", "全部")
            SelectionFilter.ACTIVE_LAYER -> language.text("Current layer", "当前图层")
            SelectionFilter.CURRENT_BRUSH -> language.text("Current brush", "当前笔刷")
            SelectionFilter.CURRENT_COLOR -> language.text("Current color", "当前颜色")
        }
    }, filters.indexOf(s.selectionFilter)) { input.change { copy(selectionFilter = filters[it]) } }
    // Pixel art always moves selections by whole pixels; the marquee's transform rows have the method already.
    if (input.pixelSizes || (input.idleTransform != null && (shape == SelectionShape.RECTANGLE || shape == SelectionShape.ELLIPSE))) return result
    val methods = SelectionInterpolation.entries
    result += choiceSetting("select.interpolation", language.text("Interpolation", "插值"), methods.map { interpolationLabel(it, language) },
        methods.indexOf(s.selectionInterpolation)) { input.change { copy(selectionInterpolation = methods[it]) } }
    return result
}

/**
 * The selection pen's and eraser's brush, in the reference app's order: edge hardness in five
 * steps, size, minimum size by pressure, density, minimum density by pressure.
 */
private fun selectionPenSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val edges = listOf(language.text("Softest", "最柔"), language.text("Soft", "柔"), language.text("Medium", "中"),
        language.text("Hard", "硬"), language.text("Hardest", "最硬"))
    val rows = mutableListOf(
        choiceSetting("select.penEdge", language.text("Edge hardness", "边缘硬度"), edges, s.selectionPenHardness.coerceIn(0, SelectionPenBrush.HARDEST)) {
            input.change { copy(selectionPenHardness = it) }
        },
        pixelSetting(Ids.SELECT_PEN_SIZE, language.text("Size", "大小"), s.selectionBrushSize, 4f..300f) { input.change { copy(selectionBrushSize = it) } },
        switchSetting("select.penPressureSize", language.text("Size by pressure", "笔压影响大小"), s.selectionPenPressureSize) {
            input.change { copy(selectionPenPressureSize = it) }
        },
    )
    if (s.selectionPenPressureSize) rows += percentSetting("select.penMinSize", language.text("Minimum size", "最小大小"), s.selectionPenMinSize, 0f..1f) {
        input.change { copy(selectionPenMinSize = it) }
    }
    rows += percentSetting("select.penDensity", language.text("Density", "浓度"), s.selectionPenDensity, 0f..1f) { input.change { copy(selectionPenDensity = it) } }
    rows += switchSetting("select.penPressureDensity", language.text("Density by pressure", "笔压影响浓度"), s.selectionPenPressureDensity) {
        input.change { copy(selectionPenPressureDensity = it) }
    }
    if (s.selectionPenPressureDensity) rows += percentSetting("select.penMinDensity", language.text("Minimum density", "最小浓度"), s.selectionPenMinDensity, 0f..1f) {
        input.change { copy(selectionPenMinDensity = it) }
    }
    return rows
}

/** The lassos': OK and Cancel for an outline left open, edge smoothing, and selecting only the areas the outline encloses. */
private fun lassoSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val extras = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences).autoSelect
    fun set(next: app.inkloom.settings.AutoSelectExtras) = input.change {
        copy(canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(canvasPreferences).copy(autoSelect = next).encode())
    }
    val rows = mutableListOf<ToolSetting>()
    if (s.selectionShape == SelectionShape.POLYLINE || s.lassoMultipleInput) rows += commandSetting("lasso.finish", listOf(
        language.text("OK", "确定") to { input.onSelectionContour(true) },
        language.text("Cancel", "取消") to { input.onSelectionContour(false) }), enabled = input.selectionContourOpen)
    // The drawn areas are taken whole: their edges have nothing to smooth.
    rows += switchSetting("lasso.antiAlias", language.text("Anti-aliasing", "消除锯齿"), extras.lassoAntiAlias) { set(extras.copy(lassoAntiAlias = it)) }
    rows += switchSetting("lasso.enclosed", language.text("Select enclosed areas", "选择闭合区域"), extras.lassoEnclosed) { set(extras.copy(lassoEnclosed = it)) }
    if (extras.lassoEnclosed) rows += regionSamplingSettings(RegionSamplingState(extras.lassoSampling, extras.lassoTransparencyTolerance,
        extras.lassoColorTolerance, extras.lassoGapPixels, s.autoSelectReferenceTarget, antiAlias = false),
        RegionSamplingIds("lasso.tolerance", "lasso.gap", "lasso"), language,
        onSampling = { set(extras.copy(lassoSampling = it)) },
        onTransparencyTolerance = { set(extras.copy(lassoTransparencyTolerance = it)) },
        onColorTolerance = { set(extras.copy(lassoColorTolerance = it)) },
        onLeakPrevention = { set(extras.copy(lassoGapPixels = it)) },
        onReference = { input.change { copy(autoSelectReferenceTarget = it) } },
        onAntiAlias = null, modes = RegionSampling.LASSO,
        selection = RegionSelectionOptions(extras.lassoFewerMisses, { set(extras.copy(lassoFewerMisses = it)) },
            extras.lassoExpandPixels, 0f..64f, { set(extras.copy(lassoExpandPixels = it)) },
            extras.lassoIgnoreSelected, { set(extras.copy(lassoIgnoreSelected = it)) }))
    return rows.map(ToolSetting::alwaysShown)
}

/** The magic wand's sampling, as the bucket's (the reference app's options). */
private fun magicWandSamplingSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val extras = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences).autoSelect
    fun setExtras(next: app.inkloom.settings.AutoSelectExtras) = input.change {
        copy(canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(canvasPreferences).copy(autoSelect = next).encode())
    }
    return regionSamplingSettings(RegionSamplingState(RegionSampling.of(s.selectionEnclosedTransparent, s.selectionContiguous,
        extras.softLines, extras.drawnArea),
        s.selectionTransparencyTolerance, s.selectionThreshold, extras.closeGap(s.selectionCloseGapLevel), s.autoSelectReferenceTarget, extras.antiAlias),
        RegionSamplingIds(Ids.SELECT_TOLERANCE, Ids.SELECT_GAP, "select"), input.language,
        onSampling = { mode -> input.change { copy(selectionEnclosedTransparent = mode.byTransparency && mode != RegionSampling.DRAWN,
            selectionContiguous = mode != RegionSampling.ALL_COLORS,
            canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(canvasPreferences).copy(autoSelect = extras.copy(
                softLines = mode == RegionSampling.SOFT_TRANSPARENT, drawnArea = mode == RegionSampling.DRAWN)).encode()) } },
        onTransparencyTolerance = { input.change { copy(selectionTransparencyTolerance = it) } },
        onColorTolerance = { input.change { copy(selectionThreshold = it) } },
        onLeakPrevention = { setExtras(extras.copy(closeGapPixels = it)) },
        onReference = { input.change { copy(autoSelectReferenceTarget = it) } },
        onAntiAlias = { setExtras(extras.copy(antiAlias = it)) },
        modes = RegionSampling.entries,
        selection = RegionSelectionOptions(extras.fewerMisses, { setExtras(extras.copy(fewerMisses = it)) },
            extras.areaScalingPixels, -64f..64f, { setExtras(extras.copy(areaScalingPixels = it)) },
            extras.ignoreSelected, { setExtras(extras.copy(ignoreSelected = it)) })).map(ToolSetting::alwaysShown)
}

internal fun referenceTargetLabel(target: ReferenceTarget, language: UiLanguage): String = when (target) {
    ReferenceTarget.ALL_VISIBLE -> language.text("All layers", "全部图层")
    ReferenceTarget.ACTIVE_LAYER -> language.text("Current layer", "当前图层")
    ReferenceTarget.REFERENCE_LAYERS -> language.text("Reference layers", "参考图层")
    ReferenceTarget.SELECTED_LAYERS -> language.text("Selected layers", "选中的图层")
    ReferenceTarget.FOLDER_LAYERS -> language.text("Layers in folder", "文件夹内的图层")
}

internal fun selectionModeLabel(mode: SelectionMode, language: UiLanguage): String = when (mode) {
    SelectionMode.REPLACE -> language.text("New selection", "新建选区")
    SelectionMode.ADD -> language.text("Add to selection", "添加到选区")
    SelectionMode.SUBTRACT -> language.text("Subtract from selection", "从选区减去")
    SelectionMode.INTERSECT -> language.text("Intersect with selection", "与选区交叉")
}

/** What a sub tool can do with the selection there is: each tap of the magic wand adds an area or takes one away. */
internal fun selectionModes(shape: SelectionShape): List<SelectionMode> =
    if (shape == SelectionShape.MAGIC_WAND) listOf(SelectionMode.ADD, SelectionMode.SUBTRACT) else SelectionMode.entries

/** The mode a sub tool works in when [mode] is set: one it does not have is Add. */
internal fun shownSelectionMode(shape: SelectionShape, mode: SelectionMode): SelectionMode = if (mode in selectionModes(shape)) mode else SelectionMode.ADD

/** The [modes] as one row of pictures, as the Selection mode. */
private fun selectionModeSetting(mode: SelectionMode, modes: List<SelectionMode>, language: UiLanguage, onMode: (SelectionMode) -> Unit): ToolSetting =
    ToolSetting(Ids.SELECT_MODE, language.text("Selection mode", "选区模式"),
        compact = { SelectionModeButtons(mode, modes, language, onMode, Modifier.width(ContextBarValueWidth), 36.dp) }, always = true) { modifier ->
        SelectionModeButtons(mode, modes, language, onMode, modifier.fillMaxWidth(), 32.dp)
    }

@Composable
private fun SelectionModeButtons(mode: SelectionMode, modes: List<SelectionMode>, language: UiLanguage, onMode: (SelectionMode) -> Unit, modifier: Modifier, height: Dp) {
    val shape = RoundedCornerShape(8.dp)
    Row(modifier.height(height).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        modes.forEach { option ->
            val selected = option == mode
            val name = selectionModeLabel(option, language)
            Box(Modifier.weight(1f).height(height).clip(shape).background(if (selected) SageContainer else Field)
                .border(1.dp, if (selected) Ink.copy(alpha = .35f) else OutlineSoft, shape)
                .selectable(selected = selected, role = Role.RadioButton) { onMode(option) }
                .semantics { contentDescription = name }.testTag(SelectionModeTagPrefix + option.name),
                contentAlignment = Alignment.Center) {
                SelectionModeGlyph(option, if (selected) Ink else MutedInk)
            }
        }
    }
}
