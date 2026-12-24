package app.inkloom.settings

import kotlinx.serialization.Serializable

/** Preferences > Tool, with the standard defaults. */
@Serializable
data class ToolPreferences(
    /** Holding a tool's key switches to it only while held, when held at least [temporaryMillis]. */
    val temporarySwitch: Boolean = true,
    val temporaryMillis: Int = 500,
    /** Movement before a drag starts, in screen pixels: shorter is a tap. */
    val dragStartPx: Int = 3,
    /** Changing brush size by dragging on the canvas starts from the current size; off, the drag's length is the size. */
    val sizeDragFromCurrent: Boolean = true,
    /** Show the brush size shape at the canvas centre while the size changes. */
    val sizeShapeAtCenter: Boolean = true,
    /** With Shift held, a line from the last stroke's end to the pen shows where a Shift line would go. */
    val shiftLinePreview: Boolean = true,
    /** A figure being made by taps (polyline, curve) is confirmed by a double tap. */
    val figureDoubleTapConfirm: Boolean = true,
    /** Transparent colour on a layer with Lock transparent pixels paints white. */
    val lockedTransparentWhite: Boolean = false,
    /** The eraser, and brushes that erase, work on a layer with Lock transparent pixels. */
    val eraseLockedTransparent: Boolean = false,
    /** Figure tool guidelines: how a figure being made is shown. */
    val figureGuidelines: FigureGuidelines = FigureGuidelines.LINE_POINTS,
    /** A finger or mouse stroke's pressure is lowered at its start and end. */
    val fingerPressureTaper: Boolean = false,
)

/** Figure tool guidelines: the line as it will be drawn or a thin simple line, with or without its control points. */
@Serializable
enum class FigureGuidelines(val linePreview: Boolean, val points: Boolean) {
    LINE(true, false), SIMPLE(false, false), LINE_POINTS(true, true), SIMPLE_POINTS(false, true)
}

/** Preferences > Command. */
@Serializable
data class CommandPreferences(
    /** A transform is confirmed by a double tap on the canvas. */
    val transformDoubleTapConfirm: Boolean = false,
    /** Clipboard SVG code pastes as vector lines (true) or as an image (false). */
    val svgAsVectorLines: Boolean = true,
    /** Transform moves only raster, vector and selection layers and layer masks: objects and generated layers stay. */
    val transformPixelLayersOnly: Boolean = false,
)

/** Preferences > Ruler/Unit and Layer/Frame display colours and opacities. */
@Serializable
data class DisplayPreferences(
    /** Rulers that do not snap (snapping off) show in this colour. */
    val nonSnappingRulerColor: Long = 0xFF9A9A9AL,
    val gridColor: Long = 0xFF7A8CA8L,
    val gridDivisionColor: Long = 0xFFB4C0D2L,
    /** Opacity of rulers, the grid and crop marks. */
    val rulerOpacity: Float = .4f,
    /** Opacity of the vector centre line (vector paths) display. */
    val vectorPathOpacity: Float = .7f,
    /** The 2D camera frame's colour and opacity. */
    val cameraColor: Long = 0xFF2F62E0L,
    val cameraOpacity: Float = .8f,
    /** Layer mask area: its opacity, and whether a new mask shows its area. */
    val maskOpacity: Float = .3f,
    val showMaskOnCreate: Boolean = false,
    /** Pixels per inch of this screen, for View > Print size; 0 uses the screen's own. */
    val printSizeDpi: Float = 0f,
    /** Layer/Frame: the frame border gutters, page pixels, between left and right frames and between upper and lower ones. */
    val frameGutterLeftRight: Float = 50f,
    val frameGutterTopBottom: Float = 20f,
)

/** Preferences > Color conversion > Default profile when saving, for a canvas with no profile of its own. */
enum class SaveProfileDefault { PREFERENCES_RGB, DOCUMENT }

/** Preferences > File (and Color conversion's Default profile when saving). */
@Serializable
data class FilePreferences(
    /** PNG compression: zlib level 1 (low, fast), 6 (medium, the recommended) or 9 (high, slow). */
    val pngCompressionLevel: Int = 6,
    /** A canvas with no colour profile of its own embeds Preferences' RGB profile (the default) or none, as the document is. */
    val defaultSaveProfile: SaveProfileDefault = SaveProfileDefault.PREFERENCES_RGB,
)
