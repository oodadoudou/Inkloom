package app.inkloom.ui

import app.inkloom.document.FigureKind
import app.inkloom.document.ShapeOutput
import app.inkloom.settings.FigureAspect
import app.inkloom.settings.FigureColorSource
import app.inkloom.settings.FigureLineFill
import app.inkloom.settings.FigureOptions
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
    if (kind.cornered) {
        result += choiceSetting("figure.cornerBy", language.text("Corners by", "圆角方式"),
            listOf(language.text("Ratio", "比例"), language.text("Length", "长度")), if (o.cornerByLength) 1 else 0) {
            set(o.copy(cornerByLength = it == 1))
        }
        result += if (o.cornerByLength) pixelSetting("figure.cornerLength", language.text("Roundness", "圆角"), o.cornerLength,
            0f..200f) { set(o.copy(cornerLength = it)) }
        else percentSetting("figure.roundness", language.text("Roundness", "圆角"), o.cornerRoundness, 0f..1f) { set(o.copy(cornerRoundness = it)) }
    }
    if (kind.boxed) {
        result += switchSetting("figure.fromCenter", language.text("From center", "从中心开始"), o.startFromCenter) { set(o.copy(startFromCenter = it)) }
        val aspects = FigureAspect.entries
        result += choiceSetting("figure.aspect", language.text("Aspect", "纵横比"), aspects.map {
            when (it) {
                FigureAspect.FREE -> language.text("Free", "自由")
                FigureAspect.RATIO -> language.text("Ratio", "比例")
                FigureAspect.SIZE -> language.text("Size", "尺寸")
            }
        }, aspects.indexOf(o.aspect)) { set(o.copy(aspect = aspects[it])) }
        if (o.aspect != FigureAspect.FREE) {
            val range = if (o.aspect == FigureAspect.RATIO) 1f..100f else FigureOptions.MINIMUM_ASPECT..FigureOptions.MAXIMUM_ASPECT
            val unit = if (o.aspect == FigureAspect.SIZE) " px" else ""
            result += barSetting("figure.width", language.text("Width", "宽"), ToolSettingValue(o.aspectWidth.coerceIn(range), range,
                { "${it.roundToInt()}$unit" }, { set(o.copy(aspectWidth = it.roundToInt().toFloat())) }))
            result += barSetting("figure.height", language.text("Height", "高"), ToolSettingValue(o.aspectHeight.coerceIn(range), range,
                { "${it.roundToInt()}$unit" }, { set(o.copy(aspectHeight = it.roundToInt().toFloat())) }))
        }
    }
    if (kind.boxed || kind == FigureKind.LINE) {
        result += switchSetting("figure.adjustAngle", language.text("Adjust angle", "调整角度"), o.adjustAngle) { set(o.copy(adjustAngle = it)) }
        if (o.adjustAngle) result += barSetting("figure.snapAngle", language.text("Snap angle", "角度步进"),
            ToolSettingValue(o.snapAngleDegrees, 0f..90f, { "${it.roundToInt()}°" }, { set(o.copy(snapAngleDegrees = it.roundToInt().toFloat())) }))
    }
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
