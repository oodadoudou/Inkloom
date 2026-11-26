package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.FigureKind
import app.inkloom.document.ShapeKind
import app.inkloom.document.ShapeOutput
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.settings.shapeOutput
import app.inkloom.settings.withShapeOutput
import app.inkloom.ui.theme.Ink
import kotlin.math.roundToInt

internal fun UiLanguage.figureName(kind: FigureKind): String = when (kind) {
    FigureKind.LINE -> text("Line", "直线")
    FigureKind.CURVE -> text("Curve", "曲线")
    FigureKind.POLYLINE -> text("Polyline", "折线")
    FigureKind.RECTANGLE -> text("Rectangle", "矩形")
    FigureKind.ELLIPSE -> text("Ellipse", "椭圆")
    FigureKind.POLYGON -> text("Polygon", "多边形")
    FigureKind.SPLINE -> text("Spline", "连续曲线")
}

/** Object or brush output; it is remembered separately for notebooks and for canvas and pixel files. */
@Composable
private fun ShapeOutputChoice(settings: AppSettings, picture: Boolean, onSettings: (AppSettings) -> Unit) {
    val language = settings.language
    StudioSegmented(listOf(language.text("Object", "对象"), language.text("Brush", "画笔")),
        settings.shapeOutput(picture).ordinal, { onSettings(settings.withShapeOutput(picture, ShapeOutput.entries[it])) })
}

/** The shape tool's docked properties: output, then shapes (objects) or figures (brush). */
@Composable
internal fun ShapeToolProperties(settings: AppSettings, picture: Boolean, shapeKind: ShapeKind, onShapeKind: (ShapeKind) -> Unit,
                                 onSettings: (AppSettings) -> Unit) {
    val language = settings.language
    ShapeOutputChoice(settings, picture, onSettings)
    Text(language.text("Shape", "形状"), color = Ink, fontSize = 11.sp)
    if (settings.shapeOutput(picture) == ShapeOutput.OBJECT) {
        ShapeKind.entries.forEach { kind -> WorkspaceSubtoolRow(localizedShapeKind(kind), kind == shapeKind) { onShapeKind(kind) } }
        return
    }
    FigureKind.entries.forEach { kind -> WorkspaceSubtoolRow(language.figureName(kind), kind == settings.figureKind) { onSettings(settings.copy(figureKind = kind)) } }
    if (settings.figureKind == FigureKind.POLYGON) WorkspacePropertySlider(language.text("Sides", "边数"), "${settings.figurePolygonSides}",
        settings.figurePolygonSides.toFloat(), 3f..32f, { onSettings(settings.copy(figurePolygonSides = it.roundToInt())) })
}

/** The shape tool's choices in its dialog. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShapeToolDialogChoices(settings: AppSettings, picture: Boolean, shapeKind: ShapeKind, onShapeKind: (ShapeKind) -> Unit,
                                    onSettings: (AppSettings) -> Unit) {
    val language = settings.language
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ShapeOutputChoice(settings, picture, onSettings)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (settings.shapeOutput(picture) == ShapeOutput.OBJECT) ShapeKind.entries.forEach { kind ->
                StudioFilterChip(selected = shapeKind == kind, onClick = { onShapeKind(kind) }, label = { Text(localizedShapeKind(kind)) })
            } else FigureKind.entries.forEach { kind ->
                StudioFilterChip(selected = settings.figureKind == kind, onClick = { onSettings(settings.copy(figureKind = kind)) }, label = { Text(language.figureName(kind)) })
            }
        }
        if (settings.shapeOutput(picture) == ShapeOutput.BRUSH && settings.figureKind == FigureKind.POLYGON) StudioSliderRow(
            language.text("Sides", "边数"), settings.figurePolygonSides.toFloat(), 3f..32f, { onSettings(settings.copy(figurePolygonSides = it.roundToInt())) })
    }
}
