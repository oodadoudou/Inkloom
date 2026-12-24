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

    /** A solid glyph of the same family, for "on" states such as a set bookmark. */
    private fun solid(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 20.dp, 20.dp, 24f, 24f).apply {
            paths.forEach { data ->
                addPath(addPathNodes(data), fill = SolidColor(Color.Black), stroke = SolidColor(Color.Black), strokeLineWidth = STROKE,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
        }.build()

    /** A dot with [rings] fading halos: anti-aliasing from none (stepped) to strong, as the four buttons. */
    private fun antiAliasDot(name: String, rings: Int, stepped: Boolean = false): ImageVector =
        ImageVector.Builder(name, 20.dp, 20.dp, 24f, 24f).apply {
            val dot = if (stepped) "M10 6.5h4v1.5h2v2h1.5v4H16v2h-2v1.5h-4V16H8v-2H6.5v-4H8V8h2Z" else "M12 6.5a5.5 5.5 0 1 0 0 11a5.5 5.5 0 1 0 0-11Z"
            addPath(addPathNodes(dot), fill = SolidColor(Color.Black))
            repeat(rings) { ring ->
                val r = 7.2f + ring * 2f
                addPath(addPathNodes("M12 ${12 - r}a$r $r 0 1 0 0 ${2 * r}a$r $r 0 1 0 0-${2 * r}Z"),
                    stroke = SolidColor(Color.Black), strokeAlpha = .45f / (ring + 1), strokeLineWidth = 1.6f)
            }
        }.build()

    val AntiAliasNone by lazy { antiAliasDot("AntiAliasNone", 0, stepped = true) }
    val AntiAliasWeak by lazy { antiAliasDot("AntiAliasWeak", 0) }
    val AntiAliasMedium by lazy { antiAliasDot("AntiAliasMedium", 1) }
    val AntiAliasStrong by lazy { antiAliasDot("AntiAliasStrong", 2) }

    // Painting tools.
    val Pen by lazy { icon("Pen", "M4 20l4-1L19 8l-3-3L5 16l-1 4Z", "M14 7l3 3") }
    val Brush by lazy { icon("Brush", "M4.5 20c2.2 0 4-1.2 4-3.2a2.9 2.9 0 0 0-2.9-2.9c-1.1 0-1.8.7-1.8 1.7 0 1.7-.6 3.4.7 4.4Z", "M9.6 13.6 19.2 4l.9.9-9.6 9.6") }
    val Pencil by lazy { icon("Pencil", "M15.5 4.5l4 4L9 19H5v-4Z", "M13 7l4 4", "M5 15l4 4") }
    val Airbrush by lazy { icon("Airbrush", "M6.5 10.5h7v10h-7Z", "M8.5 10.5V7.5h3v3", "M16.5 7h.01", "M19 5h.01", "M19 9h.01", "M21 7h.01") }
    val Decoration by lazy { icon("Decoration", "M12 3.5l7.4 4.25v8.5L12 20.5l-7.4-4.25v-8.5Z") }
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
    val SelectionPen by lazy { icon("SelectionPen", "M4 10V4h6", "M4 14v2", "M14 4h2", "M9 20l1-4 7.5-7.5 3 3L13 19Z", "M15.5 10.5l3 3") }
    val MixedLasso by lazy { icon("MixedLasso", "M4.5 18.5 7 5.5l7 2c4 1 6.5 3 5 6s-6 2-8.5 3.5-4 1.5-6 1.5Z", "M7 5.5h.01", "M14 7.5h.01", "M4.5 18.5h.01") }
    val PolylineSelect by lazy { icon("PolylineSelect", "M4.5 18.5 7 5.5l9 3.5 3.5 10Z", "M4.5 18.5h.01", "M7 5.5h.01", "M16 9h.01", "M19.5 19h.01") }
    val ObjectPick by lazy { icon("ObjectPick", "M5 3.5 18.5 10l-5.8 1.8L10 17.5Z", "M12.7 11.8 18 17") }
    val Magnet by lazy { icon("Magnet", "M5 4.5v7a7 7 0 0 0 14 0v-7", "M10 4.5v7a2 2 0 0 0 4 0v-7", "M5 8.5h5", "M14 8.5h5") }
    val ShrinkSelect by lazy { icon("ShrinkSelect", "M4 8V4h4", "M16 4h4v4", "M20 16v4h-4", "M8 20H4v-4", "M9 12a3 3 0 1 0 6 0 3 3 0 1 0-6 0Z") }
    val MagicWand by lazy { icon("MagicWand", "M4.5 19.5 14.5 9.5", "M14 4v2", "M18.5 5.5 17 7", "M20 10h-2", "M11 7l1.2 1.2") }
    val Move by lazy { icon("Move", "M12 3v18", "M3 12h18", "M9.5 5.5 12 3l2.5 2.5", "M9.5 18.5 12 21l2.5-2.5", "M5.5 9.5 3 12l2.5 2.5", "M18.5 9.5 21 12l-2.5 2.5") }
    val Shape by lazy { icon("Shape", "M4 4h8v8H4Z", "M13 17a4 4 0 1 0 8 0 4 4 0 1 0-8 0Z", "M17 3.5l4 6.5h-8l4-6.5Z") }
    val Text by lazy { icon("Text", "M5 6.5V4.5h14v2", "M12 4.5v15", "M9 19.5h6") }
    val BalloonEllipse by lazy { icon("BalloonEllipse", "M12 4.5c4.7 0 8.5 2.9 8.5 6.5s-3.8 6.5-8.5 6.5c-1 0-2-.1-2.9-.4L5 19.5l1-3.6C4.4 14.7 3.5 12.9 3.5 11c0-3.6 3.8-6.5 8.5-6.5Z") }
    val BalloonRounded by lazy { icon("BalloonRounded", "M5.5 4.5h13a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H11l-4.5 3.5v-3.5h-1a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2Z") }
    val BalloonRectangle by lazy { icon("BalloonRectangle", "M3.5 4.5h17v12H11l-4.5 3.5v-3.5h-3Z") }
    val BalloonCloud by lazy { icon("BalloonCloud", "M7.5 15.5a3.2 3.2 0 0 1-.6-6.4 4.4 4.4 0 0 1 8.4-1.9 3.8 3.8 0 0 1 3.3 6.2 2.9 2.9 0 0 1-2.6 2.1Z", "M6 20h.01", "M8.5 18h.01") }
    val BalloonTail by lazy { icon("BalloonTail", "M4 6.5c0-1.4 2.7-2.5 6-2.5s6 1.1 6 2.5S13.3 9 10 9 4 7.9 4 6.5Z", "M8.5 9 18.5 20 12 8.8") }
    val BalloonRoundTail by lazy { icon("BalloonRoundTail", "M4 6.5c0-1.4 2.7-2.5 6-2.5s6 1.1 6 2.5S13.3 9 10 9 4 7.9 4 6.5Z", "M14 13a1.5 1.5 0 1 0 0 .01Z", "M18 18a1 1 0 1 0 0 .01Z") }
    val BalloonFlash by lazy { icon("BalloonFlash", "M12 3l1.8 3.6 3.9-1.6-.9 4.1 4.2 1.2-3.4 2.6 2.4 3.5-4.2-.2-.3 4.2L12 17.5l-3.5 2.4-.3-4.2-4.2.2 2.4-3.5L3 9.9l4.2-1.2-.9-4.1 3.9 1.6Z") }
    val FocusLines by lazy { icon("FocusLines", "M12 9.5a2.5 2 0 1 0 0 .01Z", "M12 3v3.5", "M12 15.5V21", "M3 12h5.5", "M15.5 12H21", "M5.5 5.5l3.5 3.5", "M15 15l3.5 3.5", "M18.5 5.5 15 9", "M9 15l-3.5 3.5") }
    val SpeedLines by lazy { icon("SpeedLines", "M3 6h14", "M7 10h14", "M3 14h11", "M9 18h12") }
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
    val Brushes by lazy { icon("Brushes", "M4.5 20c2.2 0 4-1.2 4-3.2a2.9 2.9 0 0 0-2.9-2.9c-1.1 0-1.8.7-1.8 1.7 0 1.7-.6 3.4.7 4.4Z", "M9.6 13.6 19.2 4l.9.9-9.6 9.6", "M13.5 20H20", "M16.5 16.5H20") }
    val Grid by lazy { icon("Grid", "M4 4h7v7H4Z", "M13 4h7v7h-7Z", "M4 13h7v7H4Z", "M13 13h7v7h-7Z") }
    val Navigator by lazy { icon("Navigator", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z", "M15 9l-2 4-4 2 2-4 4-2Z") }
    val History by lazy { icon("History", "M12 4a8 8 0 1 0 8 8", "M12 8v4l3 2", "M20 4v4h-4") }
    val Pages by lazy { icon("Pages", "M7 3.5h10v17H7Z", "M4 6.5v11", "M20 6.5v11") }
    val Plus by lazy { icon("Plus", "M12 5v14", "M5 12h14") }
    val Clipboard by lazy { icon("Clipboard", "M9 4.5h6v3H9Z", "M15 6h3v14.5H6V6h3") }
    val ContourLines by lazy { icon("ContourLines", "M12 3a9 8 0 1 0 0 16a9 8 0 1 0 0-16Z", "M12 7a5 4.5 0 1 0 0 9a5 4.5 0 1 0 0-9Z", "M12 10.5h.01") }
    val Crop by lazy { icon("Crop", "M6 2.5V18h15.5", "M2.5 6H18v15.5") }
    val Tone by lazy { icon("Tone", "M5.5 5.5h.01", "M12 5.5h.01", "M18.5 5.5h.01", "M8.75 9.5h.01", "M15.25 9.5h.01",
        "M5.5 13.5h.01", "M12 13.5h.01", "M18.5 13.5h.01", "M8.75 17.5h.01", "M15.25 17.5h.01") }
    val Close by lazy { icon("Close", "M6 6l12 12", "M18 6 6 18") }
    val ChevronDown by lazy { icon("ChevronDown", "M6 9l6 6 6-6") }
    val Grip by lazy { icon("Grip", "M9 6h.01", "M15 6h.01", "M9 12h.01", "M15 12h.01", "M9 18h.01", "M15 18h.01") }
    val Search by lazy { icon("Search", "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14Z", "M20 20l-4-4") }
    val ZoomTool by lazy { icon("ZoomTool", "M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13Z", "M20 20l-4.8-4.8", "M10.5 7.5v6", "M7.5 10.5h6") }
    val ZoomOutTool by lazy { icon("ZoomOutTool", "M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13Z", "M20 20l-4.8-4.8", "M7.5 10.5h6") }
    val Hand by lazy { icon("Hand", "M8 12V6.5a1.5 1.5 0 0 1 3 0V11", "M11 10.5V5a1.5 1.5 0 0 1 3 0v5.5",
        "M14 10.5V6.5a1.5 1.5 0 0 1 3 0V14a6 6 0 0 1-6 6h-.5a6 6 0 0 1-4.9-2.5L4 13.8a1.4 1.4 0 0 1 2.2-1.7L8 14") }
    val MoveLayer by lazy { icon("MoveLayer", "M12 3v6", "M9.5 5.5 12 3l2.5 2.5", "M5 13l7 3.5 7-3.5-7-3.5-7 3.5Z", "M5 17l7 3.5 7-3.5") }
    val Eye by lazy { icon("Eye", "M2.5 12S6 6 12 6s9.5 6 9.5 6-3.5 6-9.5 6S2.5 12 2.5 12Z", "M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z") }
    val Lock by lazy { icon("Lock", "M7.5 11V8a4.5 4.5 0 0 1 9 0v3", "M5.5 11h13v9.5h-13Z") }
    val ChevronUp by lazy { icon("ChevronUp", "M6 15l6-6 6 6") }
    val ChevronLeft by lazy { icon("ChevronLeft", "M15 6l-6 6 6 6") }
    // Timeline transport: go to start / end, previous / next frame, play, stop, loop play.
    val Play by lazy { solid("Play", "M8 5.5v13l10-6.5Z") }
    val Stop by lazy { solid("Stop", "M7 7h10v10H7Z") }
    val SkipStart by lazy { icon("SkipStart", "M6.5 6v12", "M18 6.5l-8.5 5.5 8.5 5.5Z") }
    val SkipEnd by lazy { icon("SkipEnd", "M17.5 6v12", "M6 6.5l8.5 5.5-8.5 5.5Z") }
    val FramePrevious by lazy { icon("FramePrevious", "M16.5 6v12", "M13 6.5l-7 5.5 7 5.5Z") }
    val FrameNext by lazy { icon("FrameNext", "M7.5 6v12", "M11 6.5l7 5.5-7 5.5Z") }
    val PaperLayer by lazy { icon("PaperLayer", "M5.5 3.5h13v17h-13Z", "M5.5 16.5h13") }
    val Keyframe by lazy { icon("Keyframe", "M12 5l7 7-7 7-7-7Z") }
    val KeyframePrevious by lazy { icon("KeyframePrevious", "M16 7.5l4.5 4.5-4.5 4.5-4.5-4.5Z", "M8 7.5 3.5 12 8 16.5") }
    val KeyframeNext by lazy { icon("KeyframeNext", "M8 7.5l4.5 4.5L8 16.5 3.5 12Z", "M16 7.5l4.5 4.5-4.5 4.5") }
    val Loop by lazy { icon("Loop", "M17 3.5l3 3-3 3", "M4 12v-1.5a4 4 0 0 1 4-4h12", "M7 20.5l-3-3 3-3", "M20 12v1.5a4 4 0 0 1-4 4H4") }
    val ChevronRight by lazy { icon("ChevronRight", "M9 6l6 6-6 6") }
    val DoubleLeft by lazy { icon("DoubleLeft", "M12 6l-6 6 6 6", "M18 6l-6 6 6 6") }
    val DoubleRight by lazy { icon("DoubleRight", "M6 6l6 6-6 6", "M12 6l6 6-6 6") }
    val DoubleUp by lazy { icon("DoubleUp", "M6 12l6-6 6 6", "M6 18l6-6 6 6") }
    val DoubleDown by lazy { icon("DoubleDown", "M6 6l6 6 6-6", "M6 12l6 6 6-6") }
    val Check by lazy { icon("Check", "M5 12.5l4.5 4.5L19 7.5") }
    /** A value's pressure curve: dynamics on. */
    val Dynamics by lazy { icon("Dynamics", "M4.5 19.5h15", "M4.5 19.5c7 0 10.5-5 15-15") }
    /** The same curve struck through: no dynamics. */
    val DynamicsOff by lazy { icon("DynamicsOff", "M4.5 19.5h15", "M4.5 19.5c7 0 10.5-5 15-15", "M4 4l16 16") }
    /** Pressure curve presets, each the curve it applies. */
    val CurveLinear by lazy { icon("CurveLinear", "M4.5 19.5h15", "M4.5 19.5l15-15") }
    val CurveSoft by lazy { icon("CurveSoft", "M4.5 19.5h15", "M4.5 19.5C4.5 10 10 4.5 19.5 4.5") }
    val CurveHard by lazy { icon("CurveHard", "M4.5 19.5h15", "M4.5 19.5c9.5 0 15-5.5 15-15") }
    val EyeOff by lazy { icon("EyeOff", "M2.5 12S6 6 12 6c1.6 0 3 .4 4.2 1", "M21.5 12S18 18 12 18c-1.6 0-3-.4-4.2-1", "M4 4l16 16") }
    val LockOpen by lazy { icon("LockOpen", "M7.5 11V8a4.5 4.5 0 0 1 8.7-1.6", "M5.5 11h13v9.5h-13Z") }
    val Save by lazy { icon("Save", "M5 4h11l3 3v13H5Z", "M8 4v5h7V4", "M8 20v-6h8v6") }
    val Workspace by lazy { icon("Workspace", "M4 5h16v14H4Z", "M9 5v14", "M15 5v14") }

    // Panels.
    val Subtools by lazy { icon("Subtools", "M9 6h11", "M9 12h11", "M9 18h11", "M4.5 6h.01", "M4.5 12h.01", "M4.5 18h.01") }
    /** Opens every setting of a brush: a wrench, its open jaw at the top right. */
    val Wrench by lazy { icon("Wrench", "M14.5 4.2a4.5 4.5 0 0 0-4.8 6L4.6 15.3a2.1 2.1 0 0 0 3 3l5.1-5.1a4.5 4.5 0 0 0 6-4.8l-2.7 2.7-2.6-.6-.6-2.6Z") }
    val Properties by lazy { icon("Properties", "M4 7h9", "M17 7h3", "M13 7a2 2 0 1 0 4 0 2 2 0 1 0-4 0Z", "M4 17h3", "M11 17h9", "M7 17a2 2 0 1 0 4 0 2 2 0 1 0-4 0Z") }
    val Subview by lazy { icon("Subview", "M8 8h12v11H8Z", "M4 16V4h12", "M8 17l4-4 3 3 2-2 3 3") }
    val Wheel by lazy { icon("Wheel", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z", "M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7Z", "M12 3v5.5", "M12 15.5V21", "M3 12h5.5", "M15.5 12H21") }
    val Mix by lazy { icon("Mix", "M9 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12Z", "M15 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12Z") }
    val Nearby by lazy { icon("Nearby", "M9 9h6v6H9Z", "M4 4h3v3H4Z", "M17 4h3v3h-3Z", "M4 17h3v3H4Z", "M17 17h3v3h-3Z") }

    val Actions by lazy { icon("Actions", "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6Z", "M12 3v2.5", "M12 18.5V21", "M3 12h2.5", "M18.5 12H21", "M5.6 5.6l1.8 1.8", "M16.6 16.6l1.8 1.8", "M5.6 18.4l1.8-1.8", "M16.6 7.4l1.8-1.8") }

    // Files, folders and library.
    val Document by lazy { icon("Document", "M6 3.5h8l4 4v13H6Z", "M14 3.5v4h4") }
    val DocumentAdd by lazy { icon("DocumentAdd", "M6 3.5h8l4 4v13H6Z", "M14 3.5v4h4", "M12 11v6", "M9 14h6") }
    val OpenFile by lazy { icon("OpenFile", "M6 3.5h8l4 4v13H6Z", "M14 3.5v4h4", "M9 14h6", "M13 12l2 2-2 2") }
    val Folder by lazy { icon("Folder", "M3.5 6.5a1 1 0 0 1 1-1h5l2 2h8a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1Z") }
    val FolderAdd by lazy { icon("FolderAdd", "M3.5 6.5a1 1 0 0 1 1-1h5l2 2h8a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1Z", "M12 11v5", "M9.5 13.5h5") }
    val FolderMove by lazy { icon("FolderMove", "M3.5 6.5a1 1 0 0 1 1-1h5l2 2h8a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1Z", "M9 13.5h6", "M13 11.5l2 2-2 2") }
    val FolderRemove by lazy { icon("FolderRemove", "M3.5 6.5a1 1 0 0 1 1-1h5l2 2h8a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1Z", "M9.5 13.5h5") }
    val FolderImport by lazy { icon("FolderImport", "M3.5 6.5a1 1 0 0 1 1-1h5l2 2h8a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1Z", "M12 10.5v5.5", "M9.8 13.8 12 16l2.2-2.2") }
    val FolderCopy by lazy { icon("FolderCopy", "M3.5 9.5a1 1 0 0 1 1-1h3.5l2 2h5.5a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1h-11a1 1 0 0 1-1-1Z", "M7.5 5.5h4l2 2h6a1 1 0 0 1 1 1v7.5") }
    val Rename by lazy { icon("Rename", "M12.5 8h-9v8h9", "M16 5v14", "M14 5h4", "M14 19h4", "M19.5 8h1v8h-1") }
    val Download by lazy { icon("Download", "M12 4v11", "M7.5 10.5 12 15l4.5-4.5", "M5 19.5h14") }
    val Upload by lazy { icon("Upload", "M12 15V4", "M7.5 8.5 12 4l4.5 4.5", "M5 19.5h14") }
    val Archive by lazy { icon("Archive", "M4 5h16v4H4Z", "M5.5 9v10h13V9", "M10 13h4") }
    val Share by lazy { icon("Share", "M17 4.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z", "M7 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z", "M17 14.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z", "M9.2 10.8l5.6-3.1", "M9.2 13.2l5.6 3.1") }
    val External by lazy { icon("External", "M14 4.5h5.5V10", "M19.5 4.5 11 13", "M17 14v5.5H4.5V7H10") }
    val Book by lazy { icon("Book", "M12 6.5c-2-1.5-5-2-8-1.5v13c3-.5 6 0 8 1.5 2-1.5 5-2 8-1.5V5c-3-.5-6 0-8 1.5Z", "M12 6.5v13") }
    val Bookmark by lazy { icon("Bookmark", "M7 4h10v16l-5-3.5L7 20Z") }
    val BookmarkSet by lazy { solid("BookmarkSet", "M7 4h10v16l-5-3.5L7 20Z") }
    val BookmarkAdd by lazy { icon("BookmarkAdd", "M7 4h10v16l-5-3.5L7 20Z", "M12 8v6", "M9 11h6") }
    val BookmarkRemove by lazy { icon("BookmarkRemove", "M7 4h10v16l-5-3.5L7 20Z", "M9 11h6") }
    val Star by lazy { icon("Star", "M12 3.8l2.5 5.2 5.7.8-4.1 4 1 5.7-5.1-2.7-5.1 2.7 1-5.7-4.1-4 5.7-.8Z") }
    val Heart by lazy { icon("Heart", "M12 19.5s-7-4.3-7-9.3A3.8 3.8 0 0 1 12 8a3.8 3.8 0 0 1 7 2.2c0 5-7 9.3-7 9.3Z") }
    val HeartSet by lazy { solid("HeartSet", "M12 19.5s-7-4.3-7-9.3A3.8 3.8 0 0 1 12 8a3.8 3.8 0 0 1 7 2.2c0 5-7 9.3-7 9.3Z") }
    val StarSet by lazy { solid("StarSet", "M12 3.8l2.5 5.2 5.7.8-4.1 4 1 5.7-5.1-2.7-5.1 2.7 1-5.7-4.1-4 5.7-.8Z") }
    val Tag by lazy { icon("Tag", "M3.5 4.5h8.5l8 8-7.5 7.5-9-9Z", "M8 9h.01") }
    val Pin by lazy { icon("Pin", "M9 4h6", "M10 4v5l-3 4h10l-3-4V4", "M12 13v7") }
    val Home by lazy { icon("Home", "M4 11l8-7 8 7", "M6 9.5V20h12V9.5") }
    val Film by lazy { icon("Film", "M4 5h16v14H4Z", "M8 5v14", "M16 5v14", "M4 9.5h4", "M4 14.5h4", "M16 9.5h4", "M16 14.5h4") }
    val Scan by lazy { icon("Scan", "M4 8V4h4", "M16 4h4v4", "M20 16v4h-4", "M8 20H4v-4", "M8 12h8") }

    // Editing.
    val Trash by lazy { icon("Trash", "M4.5 7h15", "M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10 11v5", "M14 11v5") }
    val Copy by lazy { icon("Copy", "M8.5 8.5h11v11h-11Z", "M15.5 8.5V4.5h-11v11h4") }
    val Paste by lazy { icon("Paste", "M8.5 5H6v15h12V5h-2.5", "M9 3.5h6V7H9Z", "M9 12h6", "M9 15.5h4") }
    val Cut by lazy { icon("Cut", "M6 4.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z", "M6 14.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z", "M8 8.5 20 17", "M8 15.5 20 7") }
    val Minus by lazy { icon("Minus", "M5 12h14") }
    val MoreVertical by lazy { icon("MoreVertical", "M12 6h.01", "M12 12h.01", "M12 18h.01") }
    val Swap by lazy { icon("Swap", "M4 8h14", "M15 5l3 3-3 3", "M20 16H6", "M9 13l-3 3 3 3") }
    val Flip by lazy { icon("Flip", "M12 3v18", "M9 6.5 4 17.5h5Z", "M15 6.5l5 11h-5Z") }
    val FlipVertical by lazy { icon("FlipVertical", "M3 12h18", "M6.5 9 17.5 4v5Z", "M6.5 15l11 5v-5Z") }
    val TurnFrame by lazy { icon("TurnFrame", "M4 9h11v11H4Z", "M13 4a7 7 0 0 1 7 7", "M22 8.8 20 11l-2.3-1.9") }
    val Rotate by lazy { icon("Rotate", "M19 12a7 7 0 1 1-2.1-5", "M19.5 4.5V8H16") }
    val Reset by lazy { icon("Reset", "M5 12a7 7 0 1 0 2.1-5", "M4.5 4.5V8H8") }
    // Source image edits: invert tones, crop to the drawn content, blend edges so a texture repeats.
    val Invert by lazy { icon("Invert", "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Z", "M12 3.5v17", "M12 7.5l-4 4", "M12 12.5l-3.5 3.5") }
    val Trim by lazy { icon("Trim", "M7 3.5V17h13.5", "M3.5 7H17v13.5") }
    val Tile by lazy { icon("Tile", "M4 4h7v7H4Z", "M13 4h7v7h-7Z", "M4 13h7v7H4Z", "M13 13h7v7h-7Z", "M7.5 7.5h.01", "M16.5 16.5h.01") }
    val Merge by lazy { icon("Merge", "M7 4v4a5 5 0 0 0 5 5v7", "M17 4v4a5 5 0 0 1-5 5", "M9.5 17.5 12 20l2.5-2.5") }
    val Transform by lazy { icon("Transform", "M4 4h4v4H4Z", "M16 4h4v4h-4Z", "M4 16h4v4H4Z", "M16 16h4v4h-4Z", "M8 6h8", "M8 18h8", "M6 8v8", "M18 8v8") }
    val Expand by lazy { icon("Expand", "M14 4.5h5.5V10", "M10 19.5H4.5V14", "M19.5 4.5 14 10", "M4.5 19.5 10 14") }
    val SelectArea by lazy { icon("SelectArea", "M4 7V4h3", "M10 4h4", "M17 4h3v3", "M20 10v4", "M20 17v3h-3", "M14 20h-4", "M7 20H4v-3", "M4 14v-4") }
    val Deselect by lazy { icon("Deselect", "M4 7V4h3", "M10 4h4", "M17 4h3v3", "M20 10v4", "M20 17v3h-3", "M14 20h-4", "M7 20H4v-3", "M4 14v-4", "M8 8l8 8") }
    // Align/Distribute palette.
    val AlignLeft by lazy { icon("AlignLeft", "M4 3v18", "M7 7h10v4H7Z", "M7 13h6v4H7Z") }
    val AlignRight by lazy { icon("AlignRight", "M20 3v18", "M7 7h10v4H7Z", "M11 13h6v4h-6Z") }
    val AlignTop by lazy { icon("AlignTop", "M3 4h18", "M7 7h4v10H7Z", "M13 7h4v6h-4Z") }
    val AlignMiddle by lazy { icon("AlignMiddle", "M3 12h18", "M7 6h4v12H7Z", "M13 8.5h4v7h-4Z") }
    val AlignBottom by lazy { icon("AlignBottom", "M3 20h18", "M7 7h4v10H7Z", "M13 11h4v6h-4Z") }
    val DistributeLeft by lazy { icon("DistributeLeft", "M4 3v18", "M11 3v18", "M18 3v18", "M4 8h4v8H4Z", "M11 8h3v8h-3Z", "M18 8h2v8h-2Z") }
    val DistributeCenterX by lazy { icon("DistributeCenterX", "M6 3v18", "M12 3v18", "M18 3v18", "M4 8h4v8H4Z", "M10 9h4v6h-4Z", "M16 8h4v8h-4Z") }
    val DistributeRight by lazy { icon("DistributeRight", "M8 3v18", "M14 3v18", "M20 3v18", "M4 8h4v8H4Z", "M11 8h3v8h-3Z", "M18 8h2v8h-2Z") }
    val DistributeTop by lazy { icon("DistributeTop", "M3 4h18", "M3 11h18", "M3 18h18", "M8 4h8v4H8Z", "M8 11h8v3H8Z", "M8 18h8v2H8Z") }
    val DistributeCenterY by lazy { icon("DistributeCenterY", "M3 6h18", "M3 12h18", "M3 18h18", "M8 4h8v4H8Z", "M9 10h6v4H9Z", "M8 16h8v4H8Z") }
    val DistributeBottom by lazy { icon("DistributeBottom", "M3 8h18", "M3 14h18", "M3 20h18", "M8 4h8v4H8Z", "M8 11h8v3H8Z", "M8 18h8v2H8Z") }
    val SpaceX by lazy { icon("SpaceX", "M3 4v16", "M21 4v16", "M7 8h3v8H7Z", "M14 8h3v8h-3Z") }
    val SpaceY by lazy { icon("SpaceY", "M4 3h16", "M4 21h16", "M8 7h8v3H8Z", "M8 14h8v3H8Z") }
    val Align by lazy { icon("Align", "M4 3v18", "M7 7h13v4H7Z", "M7 13h8v4H7Z") }
    val AlignCenter by lazy { icon("AlignCenter", "M12 3v18", "M6 7h12v4H6Z", "M8.5 13h7v4h-7Z") }
    val IndentMore by lazy { icon("IndentMore", "M4 5h16", "M11 10h9", "M11 14h9", "M4 19h16", "M4 9.5l3 2.5-3 2.5") }
    val IndentLess by lazy { icon("IndentLess", "M4 5h16", "M11 10h9", "M11 14h9", "M4 19h16", "M7 9.5l-3 2.5 3 2.5") }
    val Sort by lazy { icon("Sort", "M7 4v16", "M4 17l3 3 3-3", "M14 6h6", "M14 12h4", "M14 18h2") }
    val Branch by lazy { icon("Branch", "M6 4v8a3 3 0 0 0 3 3h10", "M15 11l4 4-4 4") }
    val ClearAll by lazy { icon("ClearAll", "M5 7h14", "M7 12h12", "M9 17h10") }
    val Checklist by lazy { icon("Checklist", "M4 6.5l1.5 1.5L8.5 5", "M4 13.5l1.5 1.5 3-3", "M11 7h9", "M11 14h9") }
    val Lines by lazy { icon("Lines", "M4 6h16", "M4 10h16", "M4 14h16", "M4 18h16") }
    val Sliders by lazy { icon("Sliders", "M4 7h16", "M4 12h16", "M4 17h16", "M9 5v4", "M15 10v4", "M7 15v4") }
    val UnfoldMore by lazy { icon("UnfoldMore", "M8 9l4-4 4 4", "M8 15l4 4 4-4") }
    val UnfoldLess by lazy { icon("UnfoldLess", "M8 5l4 4 4-4", "M8 19l4-4 4 4") }
    val ArrowUp by lazy { icon("ArrowUp", "M12 19V5", "M6.5 10.5 12 5l5.5 5.5") }
    val ArrowDown by lazy { icon("ArrowDown", "M12 5v14", "M6.5 13.5 12 19l5.5-5.5") }
    val LinkOff by lazy { icon("LinkOff", "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1", "M4 4l16 16") }

    // Shapes, marks and states.
    val Mask by lazy { icon("Mask", "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Z", "M12 3.5v17", "M12 8h5", "M12 12h6.5", "M12 16h5") }
    val Nib by lazy { icon("Nib", "M12 3l5.5 7.5L12 21l-5.5-10.5Z", "M12 10.5v5", "M12 10.5h.01") }
    val GridDense by lazy { icon("GridDense", "M4 4h4v4H4Z", "M10 4h4v4h-4Z", "M16 4h4v4h-4Z", "M4 10h4v4H4Z", "M10 10h4v4h-4Z", "M16 10h4v4h-4Z", "M4 16h4v4H4Z", "M10 16h4v4h-4Z", "M16 16h4v4h-4Z") }
    /** A hue ring round a square: the even-lightness wheel. */
    val EvenLightness by lazy { icon("EvenLightness", "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z", "M8.5 8.5h7v7h-7Z", "M8.5 12h7") }
    /** A disc with one half hatched: greys. */
    val Grey by lazy { icon("Grey", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16Z", "M12 4v16", "M12 8h6.9", "M12 12h8", "M12 16h6.9") }
    val Square by lazy { icon("Square", "M5 5h14v14H5Z") }
    val Circle by lazy { icon("Circle", "M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16Z") }
    val Dot by lazy { solid("Dot", "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8Z") }
    val Triangle by lazy { icon("Triangle", "M12 4.5l8.5 15h-17Z") }
    val Cube by lazy { icon("Cube", "M12 3l8 4.5v9L12 21l-8-4.5v-9Z", "M4 7.5l8 4.5 8-4.5", "M12 12v9") }
    val CheckBox by lazy { icon("CheckBox", "M5 5h14v14H5Z", "M8.5 12l2.5 2.5 4.5-5") }
    val CheckCircle by lazy { icon("CheckCircle", "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Z", "M8 12.5l2.7 2.7L16 9.8") }
    val Alert by lazy { icon("Alert", "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Z", "M12 7.5V13", "M12 16.5h.01") }
    val Target by lazy { icon("Target", "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Z", "M12 8.5a3.5 3.5 0 1 0 0 7 3.5 3.5 0 0 0 0-7Z") }
    val Sun by lazy { icon("Sun", "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8Z", "M12 2.5v2", "M12 19.5v2", "M2.5 12h2", "M19.5 12h2", "M5.3 5.3l1.4 1.4", "M17.3 17.3l1.4 1.4", "M5.3 18.7l1.4-1.4", "M17.3 6.7l1.4-1.4") }
    val Bulb by lazy { icon("Bulb", "M9.5 17.5h5", "M10 20.5h4", "M12 3.5a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2V17h5v-.6c0-.8.4-1.5 1-2A6 6 0 0 0 12 3.5Z") }
    val Drop by lazy { icon("Drop", "M12 3.5c3 4 5.5 7 5.5 10a5.5 5.5 0 0 1-11 0c0-3 2.5-6 5.5-10Z") }
    val Filter by lazy { icon("Filter", "M4 5h16l-6 7.5V19l-4-2v-4.5Z") }
    val FilterOff by lazy { icon("FilterOff", "M4 5h16l-6 7.5V19l-4-2v-4.5Z", "M4 4l16 16") }
    val Gesture by lazy { icon("Gesture", "M4 15c2-6 4-8 5-6s-2 7 1 7 5-9 7-7-1 5 3 5") }
    val Timeline by lazy { icon("Timeline", "M3.5 17l5-6 4 3.5 7.5-8.5") }
    val CurveRuler by lazy { icon("CurveRuler", "M4 18c2-7 5-10 8-8s6 1 8-5", "M4 13c2-4 4-5 6-4") }
    val Touch by lazy { icon("Touch", "M9.5 13V5.5a1.5 1.5 0 0 1 3 0V11", "M12.5 10.5a1.5 1.5 0 0 1 3 0V12", "M15.5 11.5a1.5 1.5 0 0 1 3 0V15a5.5 5.5 0 0 1-5.5 5.5h-1A5 5 0 0 1 7.5 18l-2.3-3.6a1.4 1.4 0 0 1 2.3-1.6L9.5 15") }
    val Navigate by lazy { icon("Navigate", "M20 4 4 11l7 2 2 7Z") }
    // Keyboard modifiers, as their key-cap symbols, for the on-canvas modifier key.
    val ModifierShift by lazy { icon("ModifierShift", "M12 4.5 4.5 12H9v7.5h6V12h4.5Z") }
    val ModifierCtrl by lazy { icon("ModifierCtrl", "M6 14.5l6-6 6 6") }
    val ModifierAlt by lazy { icon("ModifierAlt", "M3.5 7h5.5l6 10h5.5", "M14.5 7h6") }
    val ModifierCtrlAlt by lazy { icon("ModifierCtrlAlt", "M8 8.5l4-4 4 4", "M3.5 12h5l5 7.5h7", "M14 12h6.5") }
    val Info by lazy { icon("Info", "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 0 0 0-17Z", "M12 11v5.5", "M12 7.6h.01") }
    val ModifierSpace by lazy { icon("ModifierSpace", "M4 11v4.5h16V11") }
    val ModifierCtrlShift by lazy { icon("ModifierCtrlShift", "M8 7.5l4-4 4 4", "M12 10l-6 6h3.5v4.5h5V16H18Z") }
    val ModifierShiftAlt by lazy { icon("ModifierShiftAlt", "M12 2.5 7 7.5h3v3.5h4V7.5h3Z", "M3.5 14.5h5l5 6h7", "M14 14.5h6.5") }
    val Keyboard by lazy { icon("Keyboard", "M3.5 6.5h17v11h-17Z", "M7 10h.01", "M10.3 10h.01", "M13.7 10h.01", "M17 10h.01", "M8 14h8") }
    val GridLines by lazy { icon("GridLines", "M4 4h16v16H4Z", "M4 9.3h16", "M4 14.7h16", "M9.3 4v16", "M14.7 4v16") }
    /** Snap to ruler / special ruler / grid: the thing with a magnet at its corner. */
    val SnapRuler by lazy { icon("SnapRuler", "M3 14 12.5 4.5l4 4L7 18Z", "M6.5 10.5l1.5 1.5", "M9.5 7.5l1.5 1.5", "M15 14.5v3a2.5 2.5 0 0 0 5 0v-3", "M17 14.5v3a.5.5 0 0 0 1 0v-3") }
    val SnapSpecialRuler by lazy { icon("SnapSpecialRuler", "M3.5 12a8.5 8.5 0 0 1 17 0", "M7 12a5 5 0 0 1 10 0", "M10.5 12a1.5 1.5 0 0 1 3 0", "M15 15v3a2.5 2.5 0 0 0 5 0v-3", "M17 15v3a.5.5 0 0 0 1 0v-3") }
    val SnapGrid by lazy { icon("SnapGrid", "M3.5 3.5h13v13h-13Z", "M3.5 10h13", "M10 3.5v13", "M15 14.5v3a2.5 2.5 0 0 0 5 0v-3", "M17 14.5v3a.5.5 0 0 0 1 0v-3") }
    /** Special ruler: parallel lines meeting a fan. */
    val SpecialRuler by lazy { icon("SpecialRuler", "M3.5 12a8.5 8.5 0 0 1 17 0", "M7 12a5 5 0 0 1 10 0", "M3.5 16.5h17", "M3.5 20h17") }
    /** Symmetrical ruler: lines crossing at a centre. */
    val SymmetryRuler by lazy { icon("SymmetryRuler", "M12 3v18", "M4.2 7.5l15.6 9", "M19.8 7.5l-15.6 9", "M10.5 12a1.5 1.5 0 0 0 3 0a1.5 1.5 0 0 0-3 0") }
    /** Ruler bar: scales along the top and the left. */
    val RulerBar by lazy { icon("RulerBar", "M3.5 3.5h17v4h-13v13h-4Z", "M10 3.5v2", "M14 3.5v2", "M18 3.5v2", "M3.5 11h2", "M3.5 15h2", "M3.5 19h2") }
    val WandOff by lazy { icon("WandOff", "M4.5 19.5 14.5 9.5", "M14 4v2", "M18.5 5.5 17 7", "M20 10h-2", "M4 4l16 16") }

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
