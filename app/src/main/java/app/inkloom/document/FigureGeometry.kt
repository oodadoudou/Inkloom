package app.inkloom.document

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** What the shape tool makes: page shape objects, or strokes of the current brush (CSP's Direct draw). */
enum class ShapeOutput { OBJECT, BRUSH }

/** CSP's Direct draw figures, painted with the current brush. */
enum class FigureKind {
    LINE, CURVE, POLYLINE, RECTANGLE, ELLIPSE, POLYGON, SPLINE;

    /** Placed point by point; a double tap or a tap on the first point ends the figure. */
    val pointByPoint: Boolean get() = this == POLYLINE || this == SPLINE
}

/** Figure outlines as x, y pairs in pixels; closed outlines repeat their first point. */
object FigureGeometry {
    /** A figure dragged from (x0, y0) to (x1, y1): a line, or a rectangle, ellipse or regular polygon in that box. */
    fun dragged(kind: FigureKind, x0: Float, y0: Float, x1: Float, y1: Float, sides: Int = 5): FloatArray = when (kind) {
        FigureKind.LINE -> floatArrayOf(x0, y0, x1, y1)
        FigureKind.RECTANGLE -> floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1, x0, y0)
        FigureKind.ELLIPSE -> {
            val rx = abs(x1 - x0) / 2f; val ry = abs(y1 - y0) / 2f
            // About one point every two pixels round the ellipse.
            val count = ceil(PI * (rx + ry) / 2.0).toInt().coerceIn(24, 4096)
            ring(count, x0, y0, x1, y1)
        }
        FigureKind.POLYGON -> ring(sides.coerceIn(3, 32), x0, y0, x1, y1)
        else -> throw IllegalArgumentException("$kind is not dragged")
    }

    /** A quadratic curve from (x0, y0) to (x1, y1) that passes through (mx, my) halfway along. */
    fun curve(x0: Float, y0: Float, x1: Float, y1: Float, mx: Float, my: Float): FloatArray {
        val cx = 2f * mx - (x0 + x1) / 2f; val cy = 2f * my - (y0 + y1) / 2f
        val reach = hypot(cx - x0, cy - y0) + hypot(x1 - cx, y1 - cy)
        val count = ceil(reach / 2f).toInt().coerceIn(8, 4096)
        return FloatArray((count + 1) * 2).also { out ->
            for (i in 0..count) {
                val t = i.toFloat() / count; val u = 1f - t
                out[i * 2] = u * u * x0 + 2f * u * t * cx + t * t * x1
                out[i * 2 + 1] = u * u * y0 + 2f * u * t * cy + t * t * y1
            }
        }
    }

    /** Straight segments ([smooth] false) or a Catmull–Rom spline through [points]. */
    fun through(points: FloatArray, smooth: Boolean, closed: Boolean): FloatArray {
        require(points.size >= 4 && points.size % 2 == 0) { "A figure needs two points" }
        return RulerGeometry.polyline(RulerShape.Path(id = "", points = points.toList(), closed = closed,
            kind = if (smooth) RulerPathKind.CURVE else RulerPathKind.POLYLINE), 1f, 1f)
    }

    /** [count] points round the ellipse in the box, starting at the top, closed. */
    private fun ring(count: Int, x0: Float, y0: Float, x1: Float, y1: Float): FloatArray {
        val cx = (x0 + x1) / 2f; val cy = (y0 + y1) / 2f
        val rx = (max(x0, x1) - min(x0, x1)) / 2f; val ry = (max(y0, y1) - min(y0, y1)) / 2f
        return FloatArray((count + 1) * 2).also { out ->
            for (i in 0..count) {
                val a = -PI / 2 + 2 * PI * (i % count) / count
                out[i * 2] = cx + rx * cos(a).toFloat()
                out[i * 2 + 1] = cy + ry * sin(a).toFloat()
            }
        }
    }
}
