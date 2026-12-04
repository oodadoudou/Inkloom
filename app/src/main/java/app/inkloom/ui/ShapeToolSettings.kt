package app.inkloom.ui

import app.inkloom.document.FigureKind
import app.inkloom.document.ShapeOutput
import app.inkloom.settings.FigureColorSource
import app.inkloom.settings.FigureLineFill
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.shapeOutput
import app.inkloom.settings.text
import app.inkloom.settings.withShapeOutput
import kotlin.math.roundToInt

/** The figure tool's settings, in palette order (CSP's Figure Tool property). */
internal fun shapeSettings(input: ToolSettingsInput): List<ToolSetting> {
    val s = input.settings
    val language = input.language
    val outputs = ShapeOutput.entries
    val result = mutableListOf(choiceSetting(Ids.SHAPE_OUTPUT, language.text("Output", "输出"),
        outputs.map { if (it == ShapeOutput.OBJECT) language.text("Object", "对象") else language.text("Brush", "画笔") },
        outputs.indexOf(s.shapeOutput(input.pictureFile))) { input.onSettings(s.withShapeOutput(input.pictureFile, outputs[it])) })
    if (s.shapeOutput(input.pictureFile) != ShapeOutput.BRUSH) return result
    if (s.figureKind == FigureKind.POLYGON) result += barSetting(Ids.SHAPE_SIDES,
        language.text("Sides", "边数"), ToolSettingValue(s.figurePolygonSides.toFloat(), 3f..32f, { it.roundToInt().toString() },
            { input.change { copy(figurePolygonSides = it.roundToInt()) } }))
    result += figureSettings(input)
    // CSP's Figure Tool property keeps its own brush rows; size and opacity are the tool's own per brush.
    result += sizeSetting(input)
    result += opacitySetting(input)
    result += figureBrushSettings(input)
    return result
}

/** Line/Fill, corners, the box and the turn after fixing, for the figures that take them. */
private fun figureSettings(input: ToolSettingsInput): List<ToolSetting> {
    val kind = input.settings.figureKind
    val o = input.settings.figureOptions
    val language = input.language
    fun set(next: FigureOptions) = input.change { copy(figureOptions = next.normalized()) }
    val result = mutableListOf<ToolSetting>()
    if (kind.boxed) {
        val modes = FigureLineFill.entries
        result += choiceSetting("figure.lineFill", language.text("Line/Fill", "线/填充"), modes.map {
            when (it) {
                FigureLineFill.LINE -> language.text("Line", "线")
                FigureLineFill.FILL -> language.text("Fill", "填充")
                FigureLineFill.BOTH -> language.text("Line and fill", "线和填充")
            }
        }, modes.indexOf(o.lineFill)) { set(o.copy(lineFill = modes[it])) }
        // CSP shows Line color and Fill color with Line and fill only.
        if (o.lineFill == FigureLineFill.BOTH) {
            result += colorSourceSettings("figure.lineColor", language.text("Line color", "线条颜色"), o.lineColor, o.lineUserColor, language,
                { set(o.copy(lineColor = it)) }, { set(o.copy(lineUserColor = it)) })
            result += colorSourceSettings("figure.fillColor", language.text("Fill color", "填充颜色"), o.fillColor, o.fillUserColor, language,
                { set(o.copy(fillColor = it)) }, { set(o.copy(fillUserColor = it)) })
        }
    }
    val rows = buildSet {
        if (kind.cornered) add(FigureInputRow.CORNERS)
        if (kind.boxed) { add(FigureInputRow.FROM_CENTER); add(FigureInputRow.ASPECT) }
        if (kind.boxed || kind == FigureKind.LINE) add(FigureInputRow.ADJUST_ANGLE)
        if (kind == FigureKind.LINE || kind.pointByPoint) add(FigureInputRow.LINE_SNAP)
        if (kind.pointByPoint) {
            add(FigureInputRow.CURVE); add(FigureInputRow.CLOSE_LINE); add(FigureInputRow.HOW_TO_SPECIFY); add(FigureInputRow.LINE_PREVIEW)
            if (kind != FigureKind.BEZIER) add(FigureInputRow.ADD_DELETE)
        }
    }
    // The Figure tool's Curve is its sub tool: Polyline (straight or quadratic), Continuous curve (spline), Bezier curve (cubic).
    val curve = when (kind) {
        FigureKind.BEZIER -> PolylineCurve.CUBIC
        FigureKind.SPLINE -> PolylineCurve.SPLINE
        else -> if (o.curve == PolylineCurve.QUADRATIC) PolylineCurve.QUADRATIC else PolylineCurve.STRAIGHT
    }
    result += figureInputRows("figure", rows, o, language, ::set, curve = curve, onCurve = { next ->
        val nextKind = when (next) {
            PolylineCurve.CUBIC -> FigureKind.BEZIER
            PolylineCurve.SPLINE -> FigureKind.SPLINE
            else -> FigureKind.POLYLINE
        }
        input.change { copy(figureKind = nextKind, figureOptions = o.copy(curve = next).normalized()) }
    })
    return result
}

/** A figure colour's source (Main, Sub, User) and, for User, its own colour. */
private fun colorSourceSettings(id: String, label: String, source: FigureColorSource, user: Int, language: app.inkloom.settings.UiLanguage,
                                onSource: (FigureColorSource) -> Unit, onUser: (Int) -> Unit): List<ToolSetting> {
    val sources = FigureColorSource.entries
    val choice = choiceSetting(id, label, sources.map {
        when (it) {
            FigureColorSource.MAIN -> language.text("Main color", "主颜色")
            FigureColorSource.SUB -> language.text("Sub color", "辅助颜色")
            FigureColorSource.USER -> language.text("User color", "用户颜色")
        }
    }, sources.indexOf(source)) { onSource(sources[it]) }
    return if (source == FigureColorSource.USER) listOf(choice, colorSetting("$id.user", language.text("Color", "颜色"), user, language, onUser)) else listOf(choice)
}
