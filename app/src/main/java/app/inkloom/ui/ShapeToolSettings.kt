package app.inkloom.ui

import app.inkloom.document.FigureKind
import app.inkloom.document.ShapeOutput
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
    if (s.shapeOutput(input.pictureFile) == ShapeOutput.BRUSH && s.figureKind == FigureKind.POLYGON) result += barSetting(Ids.SHAPE_SIDES,
        language.text("Sides", "边数"), ToolSettingValue(s.figurePolygonSides.toFloat(), 3f..32f, { it.roundToInt().toString() },
            { input.change { copy(figurePolygonSides = it.roundToInt()) } }))
    return result
}
