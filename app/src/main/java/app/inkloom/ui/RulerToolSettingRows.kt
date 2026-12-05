package app.inkloom.ui

import app.inkloom.document.RulerScaleUnit
import app.inkloom.document.RulerToolMode
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.RulerToolExtras
import app.inkloom.settings.SpecialRulerKind
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.figureInput
import app.inkloom.settings.text
import app.inkloom.settings.withFigureInput
import kotlin.math.roundToInt

private val EDITING_LAYER_MODES = setOf(RulerToolMode.STRAIGHT, RulerToolMode.CURVE, RulerToolMode.POLYLINE, RulerToolMode.RECTANGLE,
    RulerToolMode.ELLIPSE, RulerToolMode.POLYGON, RulerToolMode.PEN, RulerToolMode.SPECIAL, RulerToolMode.GUIDE, RulerToolMode.SYMMETRY, RulerToolMode.PERSPECTIVE)
private val SCALE_MODES = EDITING_LAYER_MODES - setOf(RulerToolMode.SPECIAL, RulerToolMode.GUIDE, RulerToolMode.SYMMETRY, RulerToolMode.PERSPECTIVE)

/** CSP's Create ruler, Create special ruler and Create symmetrical ruler rows, and the curve ruler's Curve. */
internal fun rulerCreateRows(input: ToolSettingsInput): List<ToolSetting> {
    val mode = input.settings.rulerToolMode
    val language = input.language
    val preferences = CanvasPreferences.decode(input.settings.canvasPreferences)
    val e = preferences.rulerTool.normalized()
    fun set(next: RulerToolExtras) = input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).copy(rulerTool = next.normalized()).encode()) }
    val rows = mutableListOf<ToolSetting>()
    if (mode == RulerToolMode.CURVE) rows += curveRow(input, language)
    if (mode == RulerToolMode.SPECIAL) rows += specialRows(e, language, ::set)
    if (mode == RulerToolMode.SYMMETRY) rows += symmetryRows(e, language, ::set)
    if (mode in EDITING_LAYER_MODES) rows += switchSetting("ruler.editingLayer", language.text("Create at editing layer", "在编辑图层上创建"),
        e.createsAtEditingLayer(mode.name)) { on -> set(e.copy(newLayerModes = if (on) e.newLayerModes - mode.name else e.newLayerModes + mode.name)) }
    if (mode in SCALE_MODES) rows += scaleRows(e, language, ::set)
    return rows
}

private fun curveRow(input: ToolSettingsInput, language: UiLanguage): List<ToolSetting> {
    val options = CanvasPreferences.decode(input.settings.canvasPreferences).figureInput(FigureInputTool.RULER)
    // The curve ruler has no straight Curve; CSP's default is a spline.
    val curves = listOf(PolylineCurve.SPLINE, PolylineCurve.QUADRATIC, PolylineCurve.CUBIC)
    return figureInputRows("ruler", setOf(FigureInputRow.CURVE), options, language, { next ->
        input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).withFigureInput(FigureInputTool.RULER, next).encode()) }
    }, curves, options.curve.takeIf { it in curves } ?: PolylineCurve.SPLINE)
}

internal fun rulerScaleLabel(unit: RulerScaleUnit, language: UiLanguage): String = when (unit) {
    RulerScaleUnit.PX -> "px"
    RulerScaleUnit.CM -> "cm"
    RulerScaleUnit.MM -> "mm"
    RulerScaleUnit.IN -> "in"
    RulerScaleUnit.PT -> "pt"
    RulerScaleUnit.Q -> "Q"
    RulerScaleUnit.EQUAL -> language.text("Equal division", "等分")
    RulerScaleUnit.GOLDEN -> language.text("Golden ratio", "黄金比例")
}

/** CSP's Scale and Number of divisions, for new rulers here and for the selected ruler in the Object tool. */
internal fun rulerScaleRows(prefix: String, on: Boolean, unit: RulerScaleUnit, divisions: Int, language: UiLanguage,
                            change: (Boolean, RulerScaleUnit, Int) -> Unit): List<ToolSetting> {
    val units = RulerScaleUnit.entries
    val rows = mutableListOf(switchSetting("$prefix.scale", language.text("Scale", "刻度"), on) { change(it, unit, divisions) })
    if (!on) return rows
    rows += choiceSetting("$prefix.scaleUnit", language.text("Unit", "单位"), units.map { rulerScaleLabel(it, language) }, units.indexOf(unit)) {
        change(true, units[it], divisions)
    }
    if (unit == RulerScaleUnit.EQUAL) rows += barSetting("$prefix.divisions", language.text("Number of divisions", "分割数"),
        ToolSettingValue(divisions.toFloat(), 2f..100f, { it.roundToInt().toString() }, { change(true, unit, it.roundToInt()) }))
    return rows
}

private fun scaleRows(e: RulerToolExtras, language: UiLanguage, set: (RulerToolExtras) -> Unit): List<ToolSetting> =
    rulerScaleRows("ruler", e.scale, e.scaleUnit, e.divisions, language) { on, unit, n -> set(e.copy(scale = on, scaleUnit = unit, divisions = n)) }

private fun angleRows(prefix: String, on: Boolean, step: Float, language: UiLanguage, change: (Boolean, Float) -> Unit): List<ToolSetting> {
    val rows = mutableListOf(switchSetting("$prefix.snapAngle", language.text("Snap angle", "吸附角度"), on) { change(it, step) })
    if (on) rows += barSetting("$prefix.angleStep", language.text("Step", "步进"),
        ToolSettingValue(step, 1f..90f, { "${it.roundToInt()}°" }, { change(true, it.roundToInt().toFloat()) }))
    return rows
}

private fun specialRows(e: RulerToolExtras, language: UiLanguage, set: (RulerToolExtras) -> Unit): List<ToolSetting> {
    val kinds = SpecialRulerKind.entries
    return listOf(choiceSetting("ruler.special", language.text("Special ruler", "特殊尺规"), kinds.map {
        when (it) {
            SpecialRulerKind.PARALLEL -> language.text("Parallel line", "平行线")
            SpecialRulerKind.PARALLEL_CURVE -> language.text("Parallel curve", "平行曲线")
            SpecialRulerKind.MULTIPLE_CURVE -> language.text("Multiple curve", "多重曲线")
            SpecialRulerKind.RADIAL -> language.text("Radial line", "放射线")
            SpecialRulerKind.RADIAL_CURVE -> language.text("Radial curve", "放射曲线")
            SpecialRulerKind.CONCENTRIC -> language.text("Concentric circle", "同心圆")
            SpecialRulerKind.GUIDE -> language.text("Guide", "参考线")
        }
    }, kinds.indexOf(e.special)) { set(e.copy(special = kinds[it])) }) + specialCurveRows(e, language, set) + concentricRows(e, language, set) +
        angleRows("ruler.special", e.specialSnapAngle, e.specialAngleStep, language) { on, step -> set(e.copy(specialSnapAngle = on, specialAngleStep = step)) }
}

/** CSP's Curve for the parallel, multiple and radial curve rulers. */
private fun specialCurveRows(e: RulerToolExtras, language: UiLanguage, set: (RulerToolExtras) -> Unit): List<ToolSetting> {
    if (!RulerCreation.placesCurve(e)) return emptyList()
    val curves = PolylineCurve.entries
    return listOf(choiceSetting("ruler.specialCurve", language.text("Curve", "曲线"), curves.map { curveLabel(it, language) }, curves.indexOf(e.specialCurve)) {
        set(e.copy(specialCurve = curves[it]))
    }, switchSetting("ruler.specialAddDelete", language.text("Add/delete points", "追加/删除控制点"), e.specialAddDeletePoints) {
        set(e.copy(specialAddDeletePoints = it))
    })
}

/** CSP's Keep aspect ratio, Width (W), Height (H) and Adjust angle after fixed for the concentric circle ruler. */
private fun concentricRows(e: RulerToolExtras, language: UiLanguage, set: (RulerToolExtras) -> Unit): List<ToolSetting> {
    if (e.special != SpecialRulerKind.CONCENTRIC) return emptyList()
    val rows = mutableListOf(switchSetting("ruler.concentricAspect", language.text("Keep aspect ratio", "保持长宽比"), e.concentricKeepAspect) { set(e.copy(concentricKeepAspect = it)) })
    if (e.concentricKeepAspect) {
        fun ratio(v: Float) = String.format(java.util.Locale.ROOT, "%.1f", v)
        rows += barSetting("ruler.concentricW", language.text("Width (W)", "宽 (W)"), ToolSettingValue(e.concentricWidth, RulerToolExtras.RATIO_RANGE,
            ::ratio, { set(e.copy(concentricWidth = (it * 10f).roundToInt() / 10f)) }))
        rows += barSetting("ruler.concentricH", language.text("Height (H)", "高 (H)"), ToolSettingValue(e.concentricHeight, RulerToolExtras.RATIO_RANGE,
            ::ratio, { set(e.copy(concentricHeight = (it * 10f).roundToInt() / 10f)) }))
    }
    rows += switchSetting("ruler.concentricAdjust", language.text("Adjust angle after fixed", "确定后调整角度"), e.concentricAdjustAngle) { set(e.copy(concentricAdjustAngle = it)) }
    return rows
}

private fun symmetryRows(e: RulerToolExtras, language: UiLanguage, set: (RulerToolExtras) -> Unit): List<ToolSetting> {
    val rows = mutableListOf(barSetting("ruler.symmetryLines", language.text("Number of lines", "线数"),
        ToolSettingValue(e.symmetryLines.toFloat(), 2f..32f, { it.roundToInt().toString() }, { set(e.copy(symmetryLines = it.roundToInt())) })))
    // CSP cannot mirror an odd number of lines.
    if (e.symmetryLines % 2 == 0) rows += switchSetting("ruler.lineSymmetry", language.text("Line symmetry", "线对称"), e.lineSymmetry) {
        set(e.copy(lineSymmetry = it))
    }
    rows += angleRows("ruler.symmetry", e.symmetrySnapAngle, e.symmetryAngleStep, language) { on, step -> set(e.copy(symmetrySnapAngle = on, symmetryAngleStep = step)) }
    return rows
}
