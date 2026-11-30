package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * CSP's Circular text: the text set along a circle of [radius] page units around the box centre,
 * glyph baselines on the circle. [clockwise] runs it round the top, heads outward; otherwise round
 * the bottom, heads inward. [even] spreads the letters evenly round the whole circle.
 */
@Serializable
data class TextCircle(val radius: Float = DEFAULT_RADIUS, val clockwise: Boolean = true, val even: Boolean = false) {
    fun normalized(): TextCircle = copy(radius = radius.takeIf(Float::isFinite)?.coerceIn(radiusRange) ?: DEFAULT_RADIUS)

    companion object {
        const val DEFAULT_RADIUS = 100f
        val radiusRange = 1f..4000f
    }
}

/** Where each letter of a circular text goes. */
object CircularTextLayout {
    /** A letter centred at ([x], [y]) on its baseline, relative to the circle centre, turned [degrees] clockwise. */
    data class Glyph(val text: String, val x: Float, val y: Float, val degrees: Float, val advance: Float)

    /**
     * Places [text]'s letters on [circle] scaled by [scale]; [advance] measures a letter at that scale.
     * Line breaks are passed over. [alignment] puts the text's start, middle or end at the top
     * (clockwise) or bottom (counter-clockwise) of the circle.
     */
    fun place(text: String, circle: TextCircle, scale: Float, alignment: InkTextAlignment, advance: (String) -> Float): List<Glyph> {
        val letters = graphemes(text).filter { it != "\n" && it != "\r" }
        if (letters.isEmpty()) return emptyList()
        val radius = circle.normalized().radius * scale
        val advances = letters.map(advance)
        // Angles in radians along the circle, measured from the top clockwise (or the bottom counter-clockwise).
        val steps = if (circle.even) List(letters.size) { (2.0 * PI / letters.size).toFloat() } else advances.map { it / radius }
        val total = steps.sum()
        val start = if (circle.even) -steps[0] / 2f else when (alignment) {
            InkTextAlignment.CENTER -> -total / 2f
            InkTextAlignment.END -> -total
            else -> 0f
        }
        var at = start
        return letters.mapIndexed { index, letter ->
            val middle = at + steps[index] / 2f
            at += steps[index]
            val s = sin(middle); val c = cos(middle)
            if (circle.clockwise) Glyph(letter, radius * s, -radius * c, Math.toDegrees(middle.toDouble()).toFloat(), advances[index])
            else Glyph(letter, radius * s, radius * c, -Math.toDegrees(middle.toDouble()).toFloat(), advances[index])
        }
    }

    /** The box a circular text needs: the circle with room for letters of [size] all round. */
    fun boxSize(circle: TextCircle, size: Float): Float = 2f * (circle.normalized().radius + size * 1.2f)

    private fun graphemes(text: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            val next = text.offsetByCodePoints(i, 1)
            out += text.substring(i, next)
            i = next
        }
        return out
    }
}
