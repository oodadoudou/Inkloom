package app.inkloom.document

import app.inkloom.settings.FigureAspect
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.PolylineCurve
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * CSP's figure input shared by every tool that drags a figure or places points: Start from center,
 * Aspect type, Snap angle and the Continuous curve's Curve. Coordinates are in any units; [unitX] and
 * [unitY] say how many of them make one page pixel on each axis, so ratios, sizes and angles are
 * measured on the page whatever the units (view pixels, page fractions).
 */
object FigureInputGeometry {
    fun rule(options: FigureOptions, square: Boolean = false) = FigureBoxRule(
        fromCenter = options.startFromCenter,
        ratio = (options.aspectWidth / options.aspectHeight).takeIf { options.aspect == FigureAspect.RATIO },
        size = (options.aspectWidth to options.aspectHeight).takeIf { options.aspect == FigureAspect.SIZE },
        square = square,
    )

    /** The box a drag from (x0, y0) to (x1, y1) makes: two opposite corners, x0, y0, x1, y1. */
    fun box(x0: Float, y0: Float, x1: Float, y1: Float, options: FigureOptions, unitX: Float = 1f, unitY: Float = 1f,
            square: Boolean = false): FloatArray {
        val b = FigureGeometry.box(x0 / unitX, y0 / unitY, x1 / unitX, y1 / unitY, rule(options, square))
        return floatArrayOf(b[0] * unitX, b[1] * unitY, b[2] * unitX, b[3] * unitY)
    }

    /** Where a line from (x0, y0) toward (x1, y1) ends under Snap angle; unchanged with it off. */
    fun lineEnd(x0: Float, y0: Float, x1: Float, y1: Float, options: FigureOptions, unitX: Float = 1f, unitY: Float = 1f): Pair<Float, Float> {
        if (!options.lineSnap) return x1 to y1
        val dx = (x1 - x0) / unitX; val dy = (y1 - y0) / unitY
        val length = hypot(dx, dy)
        if (length == 0f) return x1 to y1
        val angle = FigureGeometry.snapAngle(atan2(dy, dx), options.lineSnapDegrees)
        return x0 + length * cos(angle) * unitX to y0 + length * sin(angle) * unitY
    }

    /**
     * The line through placed [points] (x, y pairs) joined by [curve]. A quadratic Bezier takes its
     * points as anchor, control, anchor…; a cubic Bezier placed by click as anchor, control, control,
     * anchor…. A trailing control point with no anchor after it is left out.
     */
    fun joined(points: FloatArray, curve: PolylineCurve, closed: Boolean): FloatArray {
        require(points.size % 2 == 0) { "Points come in x, y pairs" }
        if (points.size < 4) return points.copyOf()
        return when (curve) {
            PolylineCurve.STRAIGHT -> FigureGeometry.through(points, smooth = false, closed = closed)
            PolylineCurve.SPLINE -> FigureGeometry.through(points, smooth = true, closed = closed)
            PolylineCurve.QUADRATIC -> beziers(points, 2, closed)
            PolylineCurve.CUBIC -> beziers(points, 3, closed)
        }
    }

    /** Bezier segments of [order] 2 or 3 over anchor, control…, anchor runs of [points]. */
    private fun beziers(points: FloatArray, order: Int, closed: Boolean): FloatArray {
        val count = points.size / 2
        // Whole segments only; the points after the last anchor are controls still waiting for theirs.
        val segments = (count - 1) / order
        val out = ArrayList<Float>(segments * 64 + 4)
        out += points[0]; out += points[1]
        fun x(i: Int) = points[i * 2]
        fun y(i: Int) = points[i * 2 + 1]
        for (s in 0 until segments) {
            val a = s * order
            val reach = (a until a + order).sumOf { hypot(x(it + 1) - x(it), y(it + 1) - y(it)).toDouble() }.toFloat()
            val steps = kotlin.math.ceil(reach / 2f).toInt().coerceIn(4, 1024)
            for (step in 1..steps) {
                val t = step.toFloat() / steps; val u = 1f - t
                if (order == 2) {
                    out += u * u * x(a) + 2f * u * t * x(a + 1) + t * t * x(a + 2)
                    out += u * u * y(a) + 2f * u * t * y(a + 1) + t * t * y(a + 2)
                } else {
                    out += u * u * u * x(a) + 3f * u * u * t * x(a + 1) + 3f * u * t * t * x(a + 2) + t * t * t * x(a + 3)
                    out += u * u * u * y(a) + 3f * u * u * t * y(a + 1) + 3f * u * t * t * y(a + 2) + t * t * t * y(a + 3)
                }
            }
        }
        if (closed && out.size >= 6) { out += out[0]; out += out[1] }
        return out.toFloatArray()
    }

    /**
     * Add/delete control points while drawing: a tap on a placed point (not the first or the last,
     * which close and finish the line) removes it; a tap on a straight segment between two placed
     * points adds one there. Returns the new points, or null when the tap did neither.
     */
    fun addOrDelete(points: FloatArray, x: Float, y: Float, reach: Float): FloatArray? {
        val count = points.size / 2
        for (i in 1 until count - 1) if (hypot(points[i * 2] - x, points[i * 2 + 1] - y) <= reach)
            return points.copyOfRange(0, i * 2) + points.copyOfRange(i * 2 + 2, points.size)
        for (i in 0 until count - 1) {
            val ax = points[i * 2]; val ay = points[i * 2 + 1]; val bx = points[i * 2 + 2]; val by = points[i * 2 + 3]
            val lx = bx - ax; val ly = by - ay
            val length2 = lx * lx + ly * ly
            if (length2 == 0f) continue
            val t = ((x - ax) * lx + (y - ay) * ly) / length2
            if (t <= 0f || t >= 1f) continue
            if (hypot(ax + t * lx - x, ay + t * ly - y) > reach) continue
            // Not on the ends, which a tap there means to use as they are.
            if (hypot(ax - x, ay - y) <= reach || hypot(bx - x, by - y) <= reach) return null
            return points.copyOfRange(0, i * 2 + 2) + floatArrayOf(x, y) + points.copyOfRange(i * 2 + 2, points.size)
        }
        return null
    }
}
