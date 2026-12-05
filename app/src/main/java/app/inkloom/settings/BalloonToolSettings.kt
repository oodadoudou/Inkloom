package app.inkloom.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The Comic tool's balloon sub tools, as CSP's Balloon tool group has them. */
@Serializable
enum class BalloonTool {
    ROUNDED, ELLIPSE, CURVE, RECTANGLE, PEN, TAIL, ROUND_TAIL,
    /** CSP's Rough rounded balloon: a rounded box whose line a rough brush paints. */
    ROUGH_ROUNDED;

    /** The balloons drawn by dragging a box. */
    val box: Boolean get() = this == ROUNDED || this == ELLIPSE || this == RECTANGLE || this == ROUGH_ROUNDED
    val tail: Boolean get() = this == TAIL || this == ROUND_TAIL
}

/** CSP's How to add: a new balloon layer for each balloon, or the selected balloon layer. */
@Serializable
enum class BalloonInsert { NEW_LAYER, SELECTED_LAYER }

/** CSP's Line/Fill: fill only, line only, or both. */
@Serializable
enum class BalloonLineFill { FILL, LINE, BOTH }

/** CSP's Line color / Fill color: the main or sub drawing colour, or a colour of its own. */
@Serializable
enum class BalloonColorSource { MAIN, SUB, USER }

/** CSP's How to bend for a balloon tail. */
@Serializable
enum class BalloonTailBend { STRAIGHT, POLYLINE, SPLINE }

/**
 * The balloon tools' settings (CSP's Create balloon and Balloon tail categories). [tool] is the
 * balloon sub tool in use on the Comic tool, or null when a frame border sub tool is.
 */
@Serializable
data class BalloonToolSettings(
    val tool: BalloonTool? = null,
    val lineFill: BalloonLineFill = BalloonLineFill.BOTH,
    /** CSP's Brush size for the balloon line, in page pixels. */
    val lineWidth: Float = 4f,
    val lineColor: BalloonColorSource = BalloonColorSource.MAIN,
    val fillColor: BalloonColorSource = BalloonColorSource.SUB,
    val lineUserArgb: Long = 0xFF000000,
    val fillUserArgb: Long = 0xFFFFFFFF,
    val fillOpacity: Float = 1f,
    /** CSP's Combine with the text in the drawing area. */
    val combineText: Boolean = true,
    /** The Balloon tail sub tool's Tail type; the Balloon round tail's is [roundTailRounded]. */
    val tailRounded: Boolean = false,
    val roundTailRounded: Boolean = true,
    val tailBend: BalloonTailBend = BalloonTailBend.STRAIGHT,
    /** CSP's Width of tail in page pixels, for the Balloon tail and the Balloon round tail. */
    val tailWidthPx: Float = 20f,
    val roundTailWidthPx: Float = 30f,
    val insert: BalloonInsert = BalloonInsert.SELECTED_LAYER,
    /** CSP's Toning: a new balloon layer shows in gray as a tone. */
    val toning: Boolean = false,
    /** CSP's Anti-aliasing: none, weak, medium, strong. */
    val antiAlias: Int = 2,
    /** The curve balloon's Curve. */
    val curve: PolylineCurve = PolylineCurve.SPLINE,
    /** Roundness of corner (0..1 of the shorter half side; 0 is off) for the rounded and the rectangle balloon. */
    val roundedCorner: Float = 1f,
    val rectangleCorner: Float = 0f,
) {
    fun normalized(): BalloonToolSettings = copy(
        lineWidth = lineWidth.takeIf(Float::isFinite)?.coerceIn(0f, MAX_LINE) ?: 4f,
        fillOpacity = fillOpacity.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 1f,
        tailWidthPx = tailWidthPx.takeIf(Float::isFinite)?.coerceIn(1f, MAX_TAIL) ?: 20f,
        roundTailWidthPx = roundTailWidthPx.takeIf(Float::isFinite)?.coerceIn(1f, MAX_TAIL) ?: 30f,
        antiAlias = antiAlias.coerceIn(0, 3),
        roundedCorner = roundedCorner.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 1f,
        rectangleCorner = rectangleCorner.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f)

    /** Whether a tail drawn with [tool] is rounded, and its width in page pixels. */
    fun tailRounded(tool: BalloonTool?): Boolean = if (tool == BalloonTool.ROUND_TAIL) roundTailRounded else tailRounded
    fun tailWidth(tool: BalloonTool?): Float = if (tool == BalloonTool.ROUND_TAIL) roundTailWidthPx else tailWidthPx

    /** The box balloon [tool]'s Roundness of corner, or null for square corners or an ellipse. */
    fun corner(tool: BalloonTool?): Float? = when (tool) {
        BalloonTool.ROUNDED, BalloonTool.ROUGH_ROUNDED -> roundedCorner
        BalloonTool.RECTANGLE -> rectangleCorner
        else -> null
    }?.takeIf { it > 0f }

    /** The line colour for drawing colours [main] and [sub] (ARGB). */
    fun lineArgb(main: Int, sub: Int): Long = color(lineColor, main, sub, lineUserArgb)

    /** The fill colour, with the fill opacity. */
    fun fillArgb(main: Int, sub: Int): Long {
        val rgb = color(fillColor, main, sub, fillUserArgb) and 0xFFFFFFL
        return (Math.round(fillOpacity.coerceIn(0f, 1f) * 255f).toLong() shl 24) or rgb
    }

    private fun color(source: BalloonColorSource, main: Int, sub: Int, user: Long): Long = when (source) {
        BalloonColorSource.MAIN -> main.toLong() and 0xFFFFFFFFL
        BalloonColorSource.SUB -> sub.toLong() and 0xFFFFFFFFL
        BalloonColorSource.USER -> user and 0xFFFFFFFFL
    } or 0xFF000000L

    companion object {
        const val MAX_LINE = 100f
        const val MAX_TAIL = 500f
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun encode(value: BalloonToolSettings): String = json.encodeToString(serializer(), value.normalized())
        fun decode(text: String?): BalloonToolSettings = if (text.isNullOrBlank() || text.length > 16 * 1024) BalloonToolSettings()
            else runCatching { json.decodeFromString(serializer(), text).normalized() }.getOrDefault(BalloonToolSettings())
    }
}
