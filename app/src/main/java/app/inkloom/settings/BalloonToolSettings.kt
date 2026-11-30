package app.inkloom.settings

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The Comic tool's balloon sub tools, as CSP's Balloon tool group has them. */
@Serializable
enum class BalloonTool { ELLIPSE, CURVE, PEN, TAIL }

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
    val tailRounded: Boolean = false,
    val tailBend: BalloonTailBend = BalloonTailBend.STRAIGHT,
    /** CSP's Width of tail, as a share of the balloon's smaller side. */
    val tailWidth: Float = .22f,
) {
    fun normalized(): BalloonToolSettings = copy(
        lineWidth = lineWidth.takeIf(Float::isFinite)?.coerceIn(0f, MAX_LINE) ?: 4f,
        fillOpacity = fillOpacity.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 1f,
        tailWidth = tailWidth.takeIf(Float::isFinite)?.coerceIn(.02f, .8f) ?: .22f)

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
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun encode(value: BalloonToolSettings): String = json.encodeToString(serializer(), value.normalized())
        fun decode(text: String?): BalloonToolSettings = if (text.isNullOrBlank() || text.length > 16 * 1024) BalloonToolSettings()
            else runCatching { json.decodeFromString(serializer(), text).normalized() }.getOrDefault(BalloonToolSettings())
    }
}
