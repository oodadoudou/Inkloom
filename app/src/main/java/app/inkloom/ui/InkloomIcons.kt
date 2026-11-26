package app.inkloom.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.inkloom.model.EditorTool

/**
 * Inkloom's one icon family: drawn on a 24-unit grid, shown at 20 dp, a 1.8-unit stroke (about 1.5 dp)
 * with round ends and joins. Every editor control uses these so weights and optical sizes match;
 * the tint comes from the content colour.
 */
internal object InkloomIcons {
    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 20.dp, 20.dp, 24f, 24f).apply {
            paths.forEach { data ->
                addPath(addPathNodes(data), stroke = SolidColor(Color.Black), strokeLineWidth = STROKE,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }.build()

    // Painting tools.
    val Pen by lazy { icon("Pen", "M4 20l4-1L19 8l-3-3L5 16l-1 4Z", "M14 7l3 3") }
    val Brush by lazy { icon("Brush", "M4.5 20c2.2 0 4-1.2 4-3.2a2.9 2.9 0 0 0-2.9-2.9c-1.1 0-1.8.7-1.8 1.7 0 1.7-.6 3.4.7 4.4Z", "M9.6 13.6 19.2 4l.9.9-9.6 9.6") }
    val Marker by lazy { icon("Marker", "M14.5 4.5l5 5-8.5 8.5H6v-5l8.5-8.5Z", "M4 20.5h8") }
    val Eraser by lazy { icon("Eraser", "M8.2 20H20", "M4.7 15.2 13.9 6a2 2 0 0 1 2.8 0l2.3 2.3a2 2 0 0 1 0 2.8L10.1 20H8.2l-3.5-3.5a1 1 0 0 1 0-1.3Z", "M9 10.9l4.6 4.6") }
    val Smudge by lazy { icon("Smudge", "M8.5 12V6a2 2 0 0 1 4 0v5", "M12.5 10a2 2 0 0 1 4 0v3.5a6 6 0 0 1-12 0V12a2 2 0 0 1 4 0") }
    val Liquify by lazy { icon("Liquify", "M3 9.5c3-3 6 3 9 0s6 3 9 0", "M3 15.5c3-3 6 3 9 0s6 3 9 0") }
    val CloneStamp by lazy { icon("CloneStamp", "M9.5 4.5h5v4.5l3.5 3V15H6v-3l3.5-3V4.5Z", "M5 19.5h14") }
    val Fill by lazy { icon("Fill", "M5 11.5 12 4.5l7 7-7 7-7-7Z", "M5 11.5h14", "M20 15.5c0 1.4 1 2 1 3a1 1 0 0 1-2 0c0-1 1-1.6 1-3Z") }
    val Gradient by lazy { icon("Gradient", "M4.5 4.5h15v15h-15Z", "M4.5 19.5l15-15", "M4.5 12l7.5-7.5", "M12 19.5l7.5-7.5") }
    val Eyedropper by lazy { icon("Eyedropper", "M14 4.5l5.5 5.5", "M16 8.5 7.3 17.2l-3.3 1 1-3.3 8.7-8.7", "M15.5 4l1.3-1.3a2.1 2.1 0 0 1 3 3L18.5 7") }
    val CorrectLine by lazy { icon("CorrectLine", "M4 17.5c3-8 6-.5 9-6.5s5-4.5 7-5", "M4 17.5h.01", "M20 6h.01") }

    // Selection, transform, objects.
    val Lasso by lazy { icon("Lasso", "M12 5c4.4 0 8 2 8 4.5S16.4 14 12 14s-8-2-8-4.5S7.6 5 12 5Z", "M7.2 13.2c-1.2 1.8-.4 3.8 1.8 3.8s2.2 2 1 3.5") }
    val MagicWand by lazy { icon("MagicWand", "M4.5 19.5 14.5 9.5", "M14 4v2", "M18.5 5.5 17 7", "M20 10h-2", "M11 7l1.2 1.2") }
    val Move by lazy { icon("Move", "M12 3v18", "M3 12h18", "M9.5 5.5 12 3l2.5 2.5", "M9.5 18.5 12 21l2.5-2.5", "M5.5 9.5 3 12l2.5 2.5", "M18.5 9.5 21 12l-2.5 2.5") }
    val Shape by lazy { icon("Shape", "M4 4h8v8H4Z", "M13 17a4 4 0 1 0 8 0 4 4 0 1 0-8 0Z", "M17 3.5l4 6.5h-8l4-6.5Z") }
    val Text by lazy { icon("Text", "M5 6.5V4.5h14v2", "M12 4.5v15", "M9 19.5h6") }
    val Note by lazy { icon("Note", "M5 4.5h14V14l-5.5 5.5H5Z", "M13.5 19.5V14H19") }
    val Link by lazy { icon("Link", "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1") }
    val Image by lazy { icon("Image", "M4 5h16v14H4Z", "M4 16l5-5 4 4 3-3 4 4", "M15 9h.01") }
    val Laser by lazy { icon("Laser", "M12 12h.01", "M12 5a7 7 0 1 0 7 7", "M12 9a3 3 0 1 0 3 3") }
    val Ruler by lazy { icon("Ruler", "M3.5 15 15 3.5l5.5 5.5L9 20.5Z", "M7.5 11l2 2", "M10.5 8l2 2", "M13.5 5l2 2") }
    val Frame by lazy { icon("Frame", "M4 4h16v16H4Z", "M4 11h9", "M13 4v16") }

    // Editor chrome.
    val Back by lazy { icon("Back", "M15 5l-7 7 7 7") }
    val Undo by lazy { icon("Undo", "M9 7 5 11l4 4", "M5 11h9a5 5 0 0 1 0 10h-2") }
    val Redo by lazy { icon("Redo", "M15 7l4 4-4 4", "M19 11h-9a5 5 0 0 0 0 10h2") }
    val More by lazy { icon("More", "M6 12h.01", "M12 12h.01", "M18 12h.01") }
    val Layers by lazy { icon("Layers", "M12 4l8 4-8 4-8-4 8-4Z", "M4 12l8 4 8-4", "M4 16l8 4 8-4") }
    val Colors by lazy { icon("Colors", "M12 3a9 9 0 1 0 0 18c1 0 1.5-.8 1.5-1.5 0-1.5 1-2 2.5-2H18a3 3 0 0 0 3-3c0-5-4-8.5-9-8.5Z", "M7.5 11.5h.01", "M10 7.5h.01", "M15 7.5h.01") }
    val Brushes by lazy { icon("Brushes", "M4 4h7v7H4Z", "M13 4h7v7h-7Z", "M4 13h7v7H4Z", "M13 13h7v7h-7Z") }
    val Navigator by lazy { icon("Navigator", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z", "M15 9l-2 4-4 2 2-4 4-2Z") }
    val History by lazy { icon("History", "M12 4a8 8 0 1 0 8 8", "M12 8v4l3 2", "M20 4v4h-4") }
    val Pages by lazy { icon("Pages", "M7 3.5h10v17H7Z", "M4 6.5v11", "M20 6.5v11") }
    val Plus by lazy { icon("Plus", "M12 5v14", "M5 12h14") }
    val Close by lazy { icon("Close", "M6 6l12 12", "M18 6 6 18") }
    val ChevronDown by lazy { icon("ChevronDown", "M6 9l6 6 6-6") }
    val Grip by lazy { icon("Grip", "M9 6h.01", "M15 6h.01", "M9 12h.01", "M15 12h.01", "M9 18h.01", "M15 18h.01") }
    val Search by lazy { icon("Search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14Z", "M20 20l-4-4") }
    val Eye by lazy { icon("Eye", "M2.5 12S6 6 12 6s9.5 6 9.5 6-3.5 6-9.5 6S2.5 12 2.5 12Z", "M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z") }
    val Lock by lazy { icon("Lock", "M7.5 11V8a4.5 4.5 0 0 1 9 0v3", "M5.5 11h13v9.5h-13Z") }
    val ChevronUp by lazy { icon("ChevronUp", "M6 15l6-6 6 6") }
    val ChevronLeft by lazy { icon("ChevronLeft", "M15 6l-6 6 6 6") }
    val ChevronRight by lazy { icon("ChevronRight", "M9 6l6 6-6 6") }
    val DoubleLeft by lazy { icon("DoubleLeft", "M12 6l-6 6 6 6", "M18 6l-6 6 6 6") }
    val DoubleRight by lazy { icon("DoubleRight", "M6 6l6 6-6 6", "M12 6l6 6-6 6") }
    val DoubleUp by lazy { icon("DoubleUp", "M6 12l6-6 6 6", "M6 18l6-6 6 6") }
    val DoubleDown by lazy { icon("DoubleDown", "M6 6l6 6 6-6", "M6 12l6 6 6-6") }
    val Check by lazy { icon("Check", "M5 12.5l4.5 4.5L19 7.5") }
    val EyeOff by lazy { icon("EyeOff", "M2.5 12S6 6 12 6c1.6 0 3 .4 4.2 1", "M21.5 12S18 18 12 18c-1.6 0-3-.4-4.2-1", "M4 4l16 16") }
    val LockOpen by lazy { icon("LockOpen", "M7.5 11V8a4.5 4.5 0 0 1 8.7-1.6", "M5.5 11h13v9.5h-13Z") }
    val Save by lazy { icon("Save", "M5 4h11l3 3v13H5Z", "M8 4v5h7V4", "M8 20v-6h8v6") }
    val Workspace by lazy { icon("Workspace", "M4 5h16v14H4Z", "M9 5v14", "M15 5v14") }

    // Panels.
    val Subtools by lazy { icon("Subtools", "M9 6h11", "M9 12h11", "M9 18h11", "M4.5 6h.01", "M4.5 12h.01", "M4.5 18h.01") }
    val Properties by lazy { icon("Properties", "M4 7h9", "M17 7h3", "M13 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0Z", "M4 17h3", "M11 17h9", "M7 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0Z") }
    val Subview by lazy { icon("Subview", "M8 8h12v11H8Z", "M4 16V4h12", "M8 17l4-4 3 3 2-2 3 3") }
    val Wheel by lazy { icon("Wheel", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z", "M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7Z", "M12 3v5.5", "M12 15.5V21", "M3 12h5.5", "M15.5 12H21") }
    val Mix by lazy { icon("Mix", "M9 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12Z", "M15 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12Z") }
    val Nearby by lazy { icon("Nearby", "M9 9h6v6H9Z", "M4 4h3v3H4Z", "M17 4h3v3h-3Z", "M4 17h3v3H4Z", "M17 17h3v3h-3Z") }

    val Actions by lazy { icon("Actions", "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6Z", "M12 3v2.5", "M12 18.5V21", "M3 12h2.5", "M18.5 12H21", "M5.6 5.6l1.8 1.8", "M16.6 16.6l1.8 1.8", "M5.6 18.4l1.8-1.8", "M16.6 7.4l1.8-1.8") }

    /** The rail icon for [tool]. */
    fun forTool(tool: EditorTool): ImageVector = when (tool) {
        EditorTool.PEN -> Brush
        EditorTool.HIGHLIGHTER -> Marker
        EditorTool.ERASER -> Eraser
        EditorTool.EYEDROPPER -> Eyedropper
        EditorTool.SELECT -> Lasso
        EditorTool.SHAPE -> Shape
        EditorTool.TEXT -> Text
        EditorTool.NOTE -> Note
        EditorTool.LINK -> Link
        EditorTool.IMAGE -> Image
        EditorTool.LASER -> Laser
        EditorTool.FILL -> Fill
        EditorTool.GRADIENT -> Gradient
        EditorTool.SMUDGE -> Smudge
        EditorTool.LIQUIFY -> Liquify
        EditorTool.CORRECT_LINE -> CorrectLine
        EditorTool.RULER -> Ruler
        EditorTool.FRAME -> Frame
    }

    private const val STROKE = 1.8f
}
