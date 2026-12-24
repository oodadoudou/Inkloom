package app.inkloom.settings

import app.inkloom.document.CanvasGuideState
import app.inkloom.document.ComicMarks
import app.inkloom.document.GridOrigin

/**
 * View menu switches and Grid/Ruler bar settings that are not fields of their own: Snap to
 * special ruler, Grid (shown), Ruler bar, the grid's divisions and origin, Selection border and
 * Selection launcher. Snap to ruler is
 * [AppSettings.snapToRulers], Snap to grid [AppSettings.gridSnapEnabled] and the gap
 * [AppSettings.gridSpacing]. Stored together as [AppSettings.viewSnap].
 */
data class ViewSnapSettings(
    val snapToSpecialRuler: Boolean = true,
    val showGrid: Boolean = false,
    val rulerBar: Boolean = false,
    val gridDivisions: Int = DEFAULT_DIVISIONS,
    val gridOrigin: GridOrigin = GridOrigin.TOP_LEFT,
    /** The origin moved by this many page pixels. */
    val originX: Float = 0f,
    val originY: Float = 0f,
    /** View > Selection border: the selection's marching ants. */
    val selectionBorder: Boolean = true,
    /** View > Selection launcher. */
    val selectionLauncher: Boolean = true,
    /** View > Crop marks/Inner border: the crop marks, bleed, inner border and safety margin of comic pages, together. */
    val cropMarksInnerBorder: Boolean = true,
    /** View > Snap > Snap to canvas edge/inner border: frames being drawn snap to them. */
    val snapToBorders: Boolean = true,
    /** View > Snap > Snap only to frame border's canvas/default border: other objects do not snap to them. */
    val snapOnlyFrameBorder: Boolean = false,
    /** View > Snap > Show guides when snapping, Snap between objects, Snap between control points. */
    val showSnapGuides: Boolean = true,
    val snapBetweenObjects: Boolean = true,
    val snapBetweenControlPoints: Boolean = true,
    /** View > Fit to navigator: the page is fitted again whenever the canvas window changes size. */
    val fitToNavigator: Boolean = false,
    /** View > Scroll bar, Show vector path, Show tone area and Show playback fps. */
    val scrollBar: Boolean = false,
    val vectorPaths: Boolean = false,
    val toneArea: Boolean = false,
    val playbackFps: Boolean = false,
    /** Webtoon: View > Show on-screen area, a phone screen's frame of [onScreenWidth] : [onScreenHeight] with the rest greyed. */
    val onScreenArea: Boolean = false,
    /** View > Transparent area: with the paper hidden, transparent parts of the canvas show a checkerboard. */
    val transparentArea: Boolean = false,
    /** View > Safety margin, apart from Crop marks/Inner border. */
    val safetyMargin: Boolean = true,
    /** View > Paper: the paper shows on the canvas (display only). */
    val paper: Boolean = true,
    /** View > Greyscale preview: the canvas in greys (display only), by luminance instead of the lightness the eye sees. */
    val greyPreview: Boolean = false,
    val greyByLuminance: Boolean = false,
    /** View > Transform launcher and Object launcher: the bars shown while transforming and for picked objects. */
    val transformLauncher: Boolean = true,
    val objectLauncher: Boolean = true,
    /** View > Text launcher: the bar under a text being typed or edited. */
    val textLauncher: Boolean = true,
    /** Animation > Show animation cels > Show editing cel only: the other layers are hidden while a cel is edited. */
    val editingCelOnly: Boolean = false,
    /** Animation > Show 2D camera frame. */
    val cameraFrame: Boolean = true,
    val onScreenWidth: Float = 9f,
    val onScreenHeight: Float = 16f,
) {
    /** How the greyscale preview and window make their greys. */
    val greyMode: app.inkloom.color.GreyMode get() = if (greyByLuminance) app.inkloom.color.GreyMode.LUMINANCE else app.inkloom.color.GreyMode.LIGHTNESS

    /** The comic page marks the canvas shows. */
    /** Whether objects other than frame borders snap to the canvas edge and inner border. */
    val objectsSnapToBorders: Boolean get() = snapToBorders && !snapOnlyFrameBorder

    val comicMarks: ComicMarks get() = ComicMarks(cropMarks = cropMarksInnerBorder, bleed = cropMarksInnerBorder, innerBorder = cropMarksInnerBorder, safetyMargin = safetyMargin)

    companion object {
        const val DEFAULT_DIVISIONS = 4
    }
}

/** `key=value` pairs; anything unknown or malformed keeps its default. */
object ViewSnapCodec {
    /**
     * [raw] as saved; before it existed the one grid switch both showed and snapped the grid, so
     * an empty record shows the grid when [legacyGridOn].
     */
    fun decode(raw: String?, legacyGridOn: Boolean = false): ViewSnapSettings {
        if (raw.isNullOrBlank()) return ViewSnapSettings(showGrid = legacyGridOn)
        val values = raw.split(',').associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
        val defaults = ViewSnapSettings()
        fun flag(key: String, fallback: Boolean) = values[key]?.let { it == "1" } ?: fallback
        fun number(key: String, fallback: Float) = values[key]?.toFloatOrNull()?.takeIf(Float::isFinite) ?: fallback
        return ViewSnapSettings(
            snapToSpecialRuler = flag("special", defaults.snapToSpecialRuler),
            showGrid = flag("grid", defaults.showGrid),
            rulerBar = flag("bar", defaults.rulerBar),
            gridDivisions = (values["div"]?.toIntOrNull() ?: defaults.gridDivisions).coerceIn(1, CanvasGuideState.MAX_DIVISIONS),
            gridOrigin = GridOrigin.entries.firstOrNull { it.name == values["origin"] } ?: defaults.gridOrigin,
            originX = number("ox", 0f),
            originY = number("oy", 0f),
            selectionBorder = flag("selb", defaults.selectionBorder),
            selectionLauncher = flag("launcher", defaults.selectionLauncher),
            cropMarksInnerBorder = flag("crop", defaults.cropMarksInnerBorder),
            snapToBorders = flag("borders", defaults.snapToBorders),
            snapOnlyFrameBorder = flag("frameonly", defaults.snapOnlyFrameBorder),
            showSnapGuides = flag("sguides", defaults.showSnapGuides),
            snapBetweenObjects = flag("sobjects", defaults.snapBetweenObjects),
            snapBetweenControlPoints = flag("spoints", defaults.snapBetweenControlPoints),
            fitToNavigator = flag("fitnav", defaults.fitToNavigator),
            scrollBar = flag("scroll", defaults.scrollBar),
            vectorPaths = flag("vpath", defaults.vectorPaths),
            toneArea = flag("tonearea", defaults.toneArea),
            playbackFps = flag("fps", defaults.playbackFps),
            onScreenArea = flag("screen", defaults.onScreenArea),
            transparentArea = flag("transparent", defaults.transparentArea),
            safetyMargin = flag("safety", defaults.safetyMargin),
            paper = flag("paper", defaults.paper),
            greyPreview = flag("grey", defaults.greyPreview),
            greyByLuminance = flag("greylum", defaults.greyByLuminance),
            transformLauncher = flag("tlauncher", defaults.transformLauncher),
            objectLauncher = flag("olauncher", defaults.objectLauncher),
            textLauncher = flag("xlauncher", defaults.textLauncher),
            editingCelOnly = flag("celonly", defaults.editingCelOnly),
            cameraFrame = flag("camera", defaults.cameraFrame),
            onScreenWidth = number("sw", defaults.onScreenWidth).coerceIn(1f, 100f),
            onScreenHeight = number("sh", defaults.onScreenHeight).coerceIn(1f, 100f),
        )
    }

    fun encode(settings: ViewSnapSettings): String = listOf(
        "special" to settings.snapToSpecialRuler.bit(), "grid" to settings.showGrid.bit(), "bar" to settings.rulerBar.bit(),
        "div" to settings.gridDivisions.toString(), "origin" to settings.gridOrigin.name,
        "ox" to settings.originX.toString(), "oy" to settings.originY.toString(),
        "selb" to settings.selectionBorder.bit(), "launcher" to settings.selectionLauncher.bit(),
        "crop" to settings.cropMarksInnerBorder.bit(),
        "borders" to settings.snapToBorders.bit(), "frameonly" to settings.snapOnlyFrameBorder.bit(), "sguides" to settings.showSnapGuides.bit(),
        "sobjects" to settings.snapBetweenObjects.bit(), "spoints" to settings.snapBetweenControlPoints.bit(),
        "fitnav" to settings.fitToNavigator.bit(), "scroll" to settings.scrollBar.bit(), "vpath" to settings.vectorPaths.bit(),
        "tonearea" to settings.toneArea.bit(), "fps" to settings.playbackFps.bit(),
        "screen" to settings.onScreenArea.bit(), "transparent" to settings.transparentArea.bit(), "safety" to settings.safetyMargin.bit(), "paper" to settings.paper.bit(),
        "grey" to settings.greyPreview.bit(), "greylum" to settings.greyByLuminance.bit(),
        "tlauncher" to settings.transformLauncher.bit(), "olauncher" to settings.objectLauncher.bit(), "xlauncher" to settings.textLauncher.bit(), "celonly" to settings.editingCelOnly.bit(), "camera" to settings.cameraFrame.bit(), "sw" to settings.onScreenWidth.toString(), "sh" to settings.onScreenHeight.toString(),
    ).joinToString(",") { (key, value) -> "$key=$value" }

    private fun Boolean.bit() = if (this) "1" else "0"

    /** [state] with [settings]' View menu grid and guide switches. */
    fun applyTo(settings: AppSettings, state: CanvasGuideState): CanvasGuideState = settings.viewSnapSettings.let { view ->
        state.copy(gridVisible = view.showGrid, gridDivisions = view.gridDivisions, gridOrigin = view.gridOrigin,
            gridOriginX = view.originX, gridOriginY = view.originY, guideSnap = view.snapToSpecialRuler)
    }
}

val AppSettings.viewSnapSettings: ViewSnapSettings get() = ViewSnapCodec.decode(viewSnap, gridSnapEnabled)

fun AppSettings.withViewSnap(change: (ViewSnapSettings) -> ViewSnapSettings): AppSettings =
    copy(viewSnap = ViewSnapCodec.encode(change(viewSnapSettings)))


