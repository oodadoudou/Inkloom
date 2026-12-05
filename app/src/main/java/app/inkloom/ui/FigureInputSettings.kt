package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.FigureAspect
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.figureInput
import app.inkloom.settings.text
import app.inkloom.settings.withFigureInput
import kotlin.math.roundToInt

/** The rows of CSP's Figure, Shape operation and Continuous curve categories a tool shows. */
internal enum class FigureInputRow { CORNERS, FROM_CENTER, ASPECT, ADJUST_ANGLE, CURVE, CLOSE_LINE, HOW_TO_SPECIFY, LINE_PREVIEW, LINE_SNAP, ADD_DELETE }

/**
 * The [rows] for [options], in CSP's order; [prefix] keeps each tool's row ids apart. [curve] and
 * [onCurve] stand in for the stored Curve where the tool picks it otherwise (the Figure tool's sub tool).
 */
internal fun figureInputRows(
    prefix: String,
    rows: Set<FigureInputRow>,
    options: FigureOptions,
    language: UiLanguage,
    set: (FigureOptions) -> Unit,
    curves: List<PolylineCurve> = PolylineCurve.entries,
    curve: PolylineCurve = options.curve,
    onCurve: (PolylineCurve) -> Unit = { set(options.copy(curve = it)) },
): List<ToolSetting> {
    val o = options
    val result = mutableListOf<ToolSetting>()
    if (FigureInputRow.CORNERS in rows) {
        result += choiceSetting("$prefix.cornerBy", language.text("Corners by", "圆角方式"),
            listOf(language.text("Ratio", "比例"), language.text("Length", "长度")), if (o.cornerByLength) 1 else 0) {
            set(o.copy(cornerByLength = it == 1))
        }
        result += if (o.cornerByLength) pixelSetting("$prefix.cornerLength", language.text("Roundness", "圆角"), o.cornerLength,
            0f..200f) { set(o.copy(cornerLength = it)) }
        else percentSetting("$prefix.roundness", language.text("Roundness", "圆角"), o.cornerRoundness, 0f..1f) { set(o.copy(cornerRoundness = it)) }
    }
    if (FigureInputRow.FROM_CENTER in rows)
        result += switchSetting("$prefix.fromCenter", language.text("From center", "从中心开始"), o.startFromCenter) { set(o.copy(startFromCenter = it)) }
    if (FigureInputRow.ASPECT in rows) result += aspectRows(prefix, o, language, set)
    if (FigureInputRow.ADJUST_ANGLE in rows) {
        result += switchSetting("$prefix.adjustAngle", language.text("Adjust angle", "调整角度"), o.adjustAngle) { set(o.copy(adjustAngle = it)) }
        if (o.adjustAngle) result += barSetting("$prefix.snapAngle", language.text("Snap angle", "角度步进"),
            ToolSettingValue(o.snapAngleDegrees, 0f..90f, { "${it.roundToInt()}°" }, { set(o.copy(snapAngleDegrees = it.roundToInt().toFloat())) }))
    }
    if (FigureInputRow.CURVE in rows && curves.size > 1) result += choiceSetting("$prefix.curve", language.text("Curve", "曲线"),
        curves.map { curveLabel(it, language) }, curves.indexOf(curve).coerceAtLeast(0)) { onCurve(curves[it]) }
    if (FigureInputRow.CLOSE_LINE in rows)
        result += switchSetting("$prefix.closeLine", language.text("Close line", "闭合线条"), o.closeLine) { set(o.copy(closeLine = it)) }
    if (FigureInputRow.HOW_TO_SPECIFY in rows && curve == PolylineCurve.CUBIC) {
        result += choiceSetting("$prefix.specify", language.text("How to specify", "指定方法"),
            listOf(language.text("By click", "点击"), language.text("By drag", "拖动")), if (o.bezierByDrag) 1 else 0) {
            set(o.copy(bezierByDrag = it == 1))
        }
        if (FigureInputRow.LINE_PREVIEW in rows && o.bezierByDrag)
            result += switchSetting("$prefix.preview", language.text("Show line preview", "显示线条预览"), o.linePreview) { set(o.copy(linePreview = it)) }
    }
    if (FigureInputRow.LINE_SNAP in rows) {
        result += switchSetting("$prefix.lineSnap", language.text("Snap angle", "吸附角度"), o.lineSnap) { set(o.copy(lineSnap = it)) }
        if (o.lineSnap) result += barSetting("$prefix.lineSnapStep", language.text("Step", "步进"),
            ToolSettingValue(o.lineSnapDegrees, 1f..90f, { "${it.roundToInt()}°" }, { set(o.copy(lineSnapDegrees = it.roundToInt().toFloat())) }))
    }
    if (FigureInputRow.ADD_DELETE in rows)
        result += switchSetting("$prefix.addDelete", language.text("Add/delete points", "追加/删除控制点"), o.addDeletePoints) { set(o.copy(addDeletePoints = it)) }
    return result
}

private fun aspectRows(prefix: String, o: FigureOptions, language: UiLanguage, set: (FigureOptions) -> Unit): List<ToolSetting> {
    val aspects = FigureAspect.entries
    val result = mutableListOf(choiceSetting("$prefix.aspect", language.text("Aspect", "纵横比"), aspects.map {
        when (it) {
            FigureAspect.FREE -> language.text("Free", "自由")
            FigureAspect.RATIO -> language.text("Ratio", "比例")
            FigureAspect.SIZE -> language.text("Size", "尺寸")
        }
    }, aspects.indexOf(o.aspect)) { set(o.copy(aspect = aspects[it], aspectKind = if (o.aspect != FigureAspect.FREE) o.aspect else o.aspectKind)) })
    if (o.aspect != FigureAspect.FREE) {
        val range = if (o.aspect == FigureAspect.RATIO) 1f..100f else FigureOptions.MINIMUM_ASPECT..FigureOptions.MAXIMUM_ASPECT
        // Size is a length: it shows in Unit of length.
        fun shown(v: Float) = if (o.aspect == FigureAspect.SIZE) DisplayUnits.wholeLength(v) else "${v.roundToInt()}"
        result += barSetting("$prefix.width", language.text("Width", "宽"), ToolSettingValue(o.aspectWidth.coerceIn(range), range,
            ::shown, { set(o.copy(aspectWidth = it.roundToInt().toFloat())) }))
        result += barSetting("$prefix.height", language.text("Height", "高"), ToolSettingValue(o.aspectHeight.coerceIn(range), range,
            ::shown, { set(o.copy(aspectHeight = it.roundToInt().toFloat())) }))
    }
    return result
}

internal fun curveLabel(curve: PolylineCurve, language: UiLanguage) = when (curve) {
    PolylineCurve.STRAIGHT -> language.text("Straight line", "直线")
    PolylineCurve.SPLINE -> language.text("Spline", "样条曲线")
    PolylineCurve.QUADRATIC -> language.text("Quadratic Bezier", "二次贝塞尔曲线")
    PolylineCurve.CUBIC -> language.text("Cubic Bezier", "三次贝塞尔曲线")
}

/** [rows] for [tool]'s own figure input, kept in the canvas preferences. */
internal fun figureInputSettings(tool: FigureInputTool, input: ToolSettingsInput, rows: Set<FigureInputRow>,
                                 curves: List<PolylineCurve> = PolylineCurve.entries): List<ToolSetting> {
    val preferences = CanvasPreferences.decode(input.settings.canvasPreferences)
    val options = preferences.figureInput(tool)
    return figureInputRows("figureInput.${tool.name.lowercase()}", rows, options, input.language, { next ->
        input.change { copy(canvasPreferences = CanvasPreferences.decode(canvasPreferences).withFigureInput(tool, next).encode()) }
    }, curves)
}
