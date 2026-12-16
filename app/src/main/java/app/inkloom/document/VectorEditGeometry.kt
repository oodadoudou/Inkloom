package app.inkloom.document

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A vector line's points in frame pixels, with each point's full width in pixels. */
internal class PixelLine(val stroke: VectorStroke, val frame: VectorFrame) {
    val count = stroke.pointCount
    val x = FloatArray(count) { frame.pixelX(stroke.x(it)) }
    val y = FloatArray(count) { frame.pixelY(stroke.y(it)) }
    val width = FloatArray(count) { frame.radius(stroke, stroke.pressure(it)) * 2f }

    /** Arc length in pixels from the first point to each point. */
    val arc: FloatArray by lazy {
        FloatArray(count).also { out -> for (i in 1 until count) out[i] = out[i - 1] + hypot(x[i] - x[i - 1], y[i] - y[i - 1]) }
    }

    /** Distance in pixels from (px, py) to the centre line. */
    fun distance(px: Float, py: Float): Float {
        if (count == 1) return hypot(px - x[0], py - y[0])
        var best = Float.MAX_VALUE
        for (i in 0 until count - 1) best = min(best, VectorEditMath.pointSegment(px, py, x[i], y[i], x[i + 1], y[i + 1]))
        return best
    }

    /** Index of the point nearest (px, py). */
    fun nearestIndex(px: Float, py: Float): Int = (0 until count).minBy { hypot(px - x[it], py - y[it]) }
}

/** A gesture's path in frame pixels as x, y and pressure triples. */
class VectorGesturePath(val points: List<Float>) {
    init { require(points.size >= 3 && points.size % 3 == 0) { "A gesture needs at least one point" } }

    val count: Int get() = points.size / 3
    fun x(i: Int) = points[i * 3]
    fun y(i: Int) = points[i * 3 + 1]
    fun pressure(i: Int) = points[i * 3 + 2]

    /** Distance from (px, py) to the path and the pressure at its nearest spot. */
    fun nearest(px: Float, py: Float): Pair<Float, Float> {
        if (count == 1) return hypot(px - x(0), py - y(0)) to pressure(0)
        var best = Float.MAX_VALUE; var pressure = pressure(0)
        for (i in 0 until count - 1) {
            val t = VectorEditMath.projection(px, py, x(i), y(i), x(i + 1), y(i + 1))
            val d = hypot(px - (x(i) + (x(i + 1) - x(i)) * t), py - (y(i) + (y(i + 1) - y(i)) * t))
            if (d < best) { best = d; pressure = pressure(i) + (pressure(i + 1) - pressure(i)) * t }
        }
        return best to pressure
    }

    fun distance(px: Float, py: Float) = nearest(px, py).first

    /** Whether the path passes within [reach] pixels of the line's centre. */
    internal fun touches(line: PixelLine, reach: Float): Boolean {
        if (!boundsNear(line, reach)) return false
        if (line.count == 1) return distance(line.x[0], line.y[0]) <= reach
        if (count == 1) return line.distance(x(0), y(0)) <= reach
        for (i in 0 until line.count - 1) for (j in 0 until count - 1) {
            if (VectorEditMath.segmentDistance(line.x[i], line.y[i], line.x[i + 1], line.y[i + 1], x(j), y(j), x(j + 1), y(j + 1)) <= reach) return true
        }
        return false
    }

    /** Left, top, right and bottom of the path. */
    private val bounds: FloatArray by lazy {
        floatArrayOf((0 until count).minOf { x(it) }, (0 until count).minOf { y(it) }, (0 until count).maxOf { x(it) }, (0 until count).maxOf { y(it) })
    }

    /** Whether the line's bounds come within [reach] pixels of the path's bounds. */
    internal fun boundsNear(line: PixelLine, reach: Float): Boolean =
        line.x.min() - reach <= bounds[2] && line.x.max() + reach >= bounds[0] && line.y.min() - reach <= bounds[3] && line.y.max() + reach >= bounds[1]
}

internal object VectorEditMath {
    /** Clamped parameter of (px, py) projected onto segment a–b. */
    fun projection(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        return if (lengthSquared <= 1e-9f) 0f else (((px - ax) * dx + (py - ay) * dy) / lengthSquared).coerceIn(0f, 1f)
    }

    fun pointSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val t = projection(px, py, ax, ay, bx, by)
        return hypot(px - (ax + (bx - ax) * t), py - (ay + (by - ay) * t))
    }

    /** Parameter along a–b where it crosses c–d, or null when they do not cross. */
    fun crossing(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Float? {
        val rx = bx - ax; val ry = by - ay; val sx = dx - cx; val sy = dy - cy
        val denominator = rx * sy - ry * sx
        if (kotlin.math.abs(denominator) < 1e-9f) return null
        val qx = cx - ax; val qy = cy - ay
        val t = (qx * sy - qy * sx) / denominator
        val u = (qx * ry - qy * rx) / denominator
        return t.takeIf { it in 0f..1f && u in 0f..1f }
    }

    fun segmentDistance(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float): Float {
        if (crossing(ax, ay, bx, by, cx, cy, dx, dy) != null) return 0f
        return min(min(pointSegment(ax, ay, cx, cy, dx, dy), pointSegment(bx, by, cx, cy, dx, dy)),
            min(pointSegment(cx, cy, ax, ay, bx, by), pointSegment(dx, dy, ax, ay, bx, by)))
    }
}

/** Per-point widths of vector lines, which correction tools change and write back. */
internal object VectorWidths {
    /** Smallest width a correction leaves, as a fraction of the line's widest point. */
    private const val MINIMUM_FRACTION = .02f

    /**
     * The line with full widths [widths] in pixels. Its diameter becomes the widest point and
     * pressure carries each point's share of it, so any width profile can be stored.
     */
    fun withWidths(line: PixelLine, widths: FloatArray, minimumFraction: Float = MINIMUM_FRACTION): VectorStroke {
        val widest = widths.max().coerceAtLeast(.1f)
        val points = ArrayList<Float>(line.count * 3)
        for (i in 0 until line.count) {
            points += line.stroke.x(i); points += line.stroke.y(i)
            points += (widths[i] / widest).coerceIn(minimumFraction, 1f)
        }
        return line.stroke.copy(points = points, diameter = (widest / line.frame.pixelsPerUnit).coerceAtLeast(.01f), minimumPressureScale = 0f)
    }

    /** The line with extra points so no gap is longer than [step] pixels. */
    fun densified(line: PixelLine, step: Float): PixelLine {
        if (line.count < 2) return line
        val stroke = line.stroke
        val points = ArrayList<Float>(stroke.points.size)
        points += stroke.x(0); points += stroke.y(0); points += stroke.pressure(0)
        var added = false
        for (i in 1 until line.count) {
            val steps = max(1, ceil(hypot(line.x[i] - line.x[i - 1], line.y[i] - line.y[i - 1]) / step).toInt().coerceAtMost(10_000))
            if (steps > 1) added = true
            for (s in 1..steps) {
                val t = s.toFloat() / steps
                points += stroke.x(i - 1) + (stroke.x(i) - stroke.x(i - 1)) * t
                points += stroke.y(i - 1) + (stroke.y(i) - stroke.y(i - 1)) * t
                points += stroke.pressure(i - 1) + (stroke.pressure(i) - stroke.pressure(i - 1)) * t
            }
        }
        return if (added) PixelLine(stroke.copy(points = points), line.frame) else line
    }
}
