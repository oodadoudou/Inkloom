package app.inkloom.document

import kotlin.math.hypot

/**
 * A spot on a line's centre: its pixel position, its distance from the queried point, the
 * segment it lies on with the parameter along it, its arc length and its half width in pixels.
 */
internal class LineSpot(val x: Float, val y: Float, val distance: Float, val segment: Int, val t: Float, val arc: Float, val radius: Float)

/** The spot on the centre line nearest (px, py). */
internal fun PixelLine.nearestSpot(px: Float, py: Float): LineSpot {
    if (count == 1) return LineSpot(x[0], y[0], hypot(px - x[0], py - y[0]), 0, 0f, 0f, width[0] * .5f)
    var best: LineSpot? = null
    for (i in 0 until count - 1) {
        val t = VectorEditMath.projection(px, py, x[i], y[i], x[i + 1], y[i + 1])
        val sx = x[i] + (x[i + 1] - x[i]) * t; val sy = y[i] + (y[i + 1] - y[i]) * t
        val d = hypot(px - sx, py - sy)
        if (best == null || d < best.distance) {
            best = LineSpot(sx, sy, d, i, t, arc[i] + (arc[i + 1] - arc[i]) * t, (width[i] + (width[i + 1] - width[i]) * t) * .5f)
        }
    }
    return checkNotNull(best)
}

/** The spot on the centre line nearest (px, py) that lies outside the arc range [skipFrom]..[skipTo]. */
internal fun PixelLine.nearestSpotOutside(px: Float, py: Float, skipFrom: Float, skipTo: Float): LineSpot? {
    var best: LineSpot? = null
    for (i in 0 until count - 1) {
        // Each segment is tested in pieces split by the skipped arc range.
        val a0 = arc[i]; val a1 = arc[i + 1]
        val length = a1 - a0
        val ranges = when {
            length <= 1e-6f -> if (a0 in skipFrom..skipTo) emptyList() else listOf(0f to 1f)
            else -> listOf(0f to ((skipFrom - a0) / length).coerceIn(0f, 1f), ((skipTo - a0) / length).coerceIn(0f, 1f) to 1f)
                .filter { (from, to) -> to - from > 1e-6f }
        }
        ranges.forEach { (from, to) ->
            val t = VectorEditMath.projection(px, py, x[i], y[i], x[i + 1], y[i + 1]).coerceIn(from, to)
            val sx = x[i] + (x[i + 1] - x[i]) * t; val sy = y[i] + (y[i + 1] - y[i]) * t
            val d = hypot(px - sx, py - sy)
            if (best?.let { d < it.distance } != false) best = LineSpot(sx, sy, d, i, t, a0 + length * t, (width[i] + (width[i + 1] - width[i]) * t) * .5f)
        }
    }
    if (count == 1 && arc[0] !in skipFrom..skipTo) return nearestSpot(px, py)
    return best
}

/** Whether the line's centre bounds come within [reach] pixels of (px, py). */
internal fun PixelLine.boundsNear(px: Float, py: Float, reach: Float): Boolean =
    x.min() - reach <= px && x.max() + reach >= px && y.min() - reach <= py && y.max() + reach >= py

/** Total centre-line length in pixels. */
internal val PixelLine.length: Float get() = if (count < 2) 0f else arc[count - 1]
