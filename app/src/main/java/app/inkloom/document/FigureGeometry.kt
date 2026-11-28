package app.inkloom.document

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/** What the shape tool makes: page shape objects, or strokes of the current brush (CSP's Direct draw). */
enum class ShapeOutput { OBJECT, BRUSH }

/** CSP's Direct draw figures, painted with the current brush. */
enum class FigureKind {
    LINE, CURVE, POLYLINE, RECTANGLE, ELLIPSE, POLYGON, SPLINE,
    /** A freehand outline filled in the main colour when the pen lifts. */
    LASSO_FILL,
    /** Anchors placed one per contact; dragging pulls out the anchor's handles. */
    BEZIER;

    /** Placed point by point; a double tap or a tap on the first point ends the figure. */
    val pointByPoint: Boolean get() = this == POLYLINE || this == SPLINE || this == BEZIER

    /** Dragged out as a box: these take Line/Fill, Start from center, Aspect type and turning. */
    val boxed: Boolean get() = this == RECTANGLE || this == ELLIPSE || this == POLYGON

    /** Has corners that Roundness of corner rounds. */
    val cornered: Boolean get() = this == RECTANGLE || this == POLYGON
}

/** How a dragged box is shaped: CSP's Start from center and Aspect type, and Shift's square. */
data class FigureBoxRule(
    val fromCenter: Boolean = false,
    /** Width over height to keep, or null. */
    val ratio: Float? = null,
    /** A fixed width and height, or null. */
    val size: Pair<Float, Float>? = null,
    /** Equal sides (Shift). */
    val square: Boolean = false,
)

/** Figure outlines as x, y pairs in pixels; closed outlines repeat their first point. */
object FigureGeometry {
    /** A figure dragged from (x0, y0) to (x1, y1): a line, or a rectangle, ellipse or regular polygon in that box. */
    fun dragged(kind: FigureKind, x0: Float, y0: Float, x1: Float, y1: Float, sides: Int = 5, roundness: Float = 0f,
                cornerLength: Float? = null): FloatArray = when (kind) {
        FigureKind.LINE -> floatArrayOf(x0, y0, x1, y1)
        FigureKind.RECTANGLE -> if (roundness > 0f || (cornerLength ?: 0f) > 0f) rounded(floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1), roundness, cornerLength)
            else floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1, x0, y0)
        FigureKind.ELLIPSE -> {
            val rx = abs(x1 - x0) / 2f; val ry = abs(y1 - y0) / 2f
            // About one point every two pixels round the ellipse.
            val count = ceil(PI * (rx + ry) / 2.0).toInt().coerceIn(24, 4096)
            ring(count, x0, y0, x1, y1)
        }
        FigureKind.POLYGON -> ring(sides.coerceIn(3, 32), x0, y0, x1, y1).let { closed ->
            if (roundness > 0f || (cornerLength ?: 0f) > 0f) rounded(closed.copyOf(closed.size - 2), roundness, cornerLength) else closed
        }
        else -> throw IllegalArgumentException("$kind is not dragged")
    }

    /**
     * The box a drag from (x0, y0) to (x1, y1) makes under [rule], as left-or-right, top-or-bottom
     * corner pairs: x0, y0, x1, y1. From the centre, the drag is half the box.
     */
    fun box(x0: Float, y0: Float, x1: Float, y1: Float, rule: FigureBoxRule): FloatArray {
        val dx = x1 - x0
        val dy = y1 - y0
        val sx = if (dx < 0f) -1f else 1f
        val sy = if (dy < 0f) -1f else 1f
        var w = abs(dx)
        var h = abs(dy)
        val fixed = rule.size
        when {
            fixed != null -> { w = if (rule.fromCenter) fixed.first / 2f else fixed.first; h = if (rule.fromCenter) fixed.second / 2f else fixed.second }
            rule.square -> { val side = max(w, h); w = side; h = side }
            rule.ratio != null && rule.ratio > 0f -> if (h == 0f || w / h > rule.ratio) h = w / rule.ratio else w = h * rule.ratio
        }
        return if (rule.fromCenter) floatArrayOf(x0 - sx * w, y0 - sy * h, x0 + sx * w, y0 + sy * h)
        else floatArrayOf(x0, y0, x0 + sx * w, y0 + sy * h)
    }

    /** A line from (x0, y0) toward (x1, y1) with its angle snapped to [stepDegrees]. */
    fun snappedLine(x0: Float, y0: Float, x1: Float, y1: Float, stepDegrees: Float = 45f): FloatArray {
        val length = hypot(x1 - x0, y1 - y0)
        val angle = snapAngle(atan2(y1 - y0, x1 - x0), stepDegrees)
        return floatArrayOf(x0, y0, x0 + length * cos(angle), y0 + length * sin(angle))
    }

    /** [radians] rounded to the nearest [stepDegrees]; a step of 0 leaves it. */
    fun snapAngle(radians: Float, stepDegrees: Float): Float {
        if (stepDegrees <= 0f) return radians
        val step = (stepDegrees * PI / 180.0).toFloat()
        return round(radians / step) * step
    }

    /** [outline] turned by [radians] about (cx, cy). */
    fun rotated(outline: FloatArray, cx: Float, cy: Float, radians: Float): FloatArray {
        if (radians == 0f) return outline
        val c = cos(radians); val s = sin(radians)
        return FloatArray(outline.size).also { out ->
            for (i in 0 until outline.size / 2) {
                val x = outline[i * 2] - cx; val y = outline[i * 2 + 1] - cy
                out[i * 2] = cx + x * c - y * s
                out[i * 2 + 1] = cy + x * s + y * c
            }
        }
    }

    /** The middle of [outline]'s bounds. */
    fun centre(outline: FloatArray): Pair<Float, Float> {
        var left = Float.MAX_VALUE; var top = Float.MAX_VALUE; var right = -Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
        for (i in 0 until outline.size / 2) {
            left = min(left, outline[i * 2]); right = max(right, outline[i * 2])
            top = min(top, outline[i * 2 + 1]); bottom = max(bottom, outline[i * 2 + 1])
        }
        return (left + right) / 2f to (top + bottom) / 2f
    }

    /**
     * The closed polygon [corners] (x, y pairs, first not repeated) with each corner cut back by
     * [roundness] of its shorter neighbouring half-edge, or by [length] pixels along each edge (at most
     * half of it), and joined by a smooth curve.
     */
    fun rounded(corners: FloatArray, roundness: Float, length: Float? = null): FloatArray {
        val count = corners.size / 2
        require(count >= 3) { "A polygon needs three corners" }
        val amount = roundness.coerceIn(0f, 1f)
        val out = ArrayList<Float>(count * 24)
        for (i in 0 until count) {
            val px = corners[i * 2]; val py = corners[i * 2 + 1]
            val ax = corners[((i + count - 1) % count) * 2]; val ay = corners[((i + count - 1) % count) * 2 + 1]
            val bx = corners[((i + 1) % count) * 2]; val by = corners[((i + 1) % count) * 2 + 1]
            val toA = hypot(ax - px, ay - py); val toB = hypot(bx - px, by - py)
            val cut = if (length != null) min(length.coerceAtLeast(0f), min(toA, toB) / 2f) else amount * min(toA, toB) / 2f
            if (cut <= 0f || toA == 0f || toB == 0f) { out += px; out += py; continue }
            val sx = px + (ax - px) / toA * cut; val sy = py + (ay - py) / toA * cut
            val ex = px + (bx - px) / toB * cut; val ey = py + (by - py) / toB * cut
            val steps = ceil(cut / 2f).toInt().coerceIn(4, 64)
            for (step in 0..steps) {
                val t = step.toFloat() / steps; val u = 1f - t
                out += u * u * sx + 2f * u * t * px + t * t * ex
                out += u * u * sy + 2f * u * t * py + t * t * ey
            }
        }
        out += out[0]; out += out[1]
        return out.toFloatArray()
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

    /**
     * Cubic Bézier segments through [anchors] (x, y pairs). [handles] holds each anchor's outgoing
     * handle as an offset (dx, dy); the incoming handle is its mirror, as a smooth anchor in CSP.
     */
    fun bezier(anchors: FloatArray, handles: FloatArray, closed: Boolean): FloatArray {
        require(anchors.size >= 4 && anchors.size % 2 == 0 && handles.size == anchors.size) { "A Bezier curve needs two anchors and their handles" }
        val count = anchors.size / 2
        val out = ArrayList<Float>(count * 32)
        out += anchors[0]; out += anchors[1]
        val segments = if (closed) count else count - 1
        for (i in 0 until segments) {
            val j = (i + 1) % count
            val x0 = anchors[i * 2]; val y0 = anchors[i * 2 + 1]
            val x3 = anchors[j * 2]; val y3 = anchors[j * 2 + 1]
            val x1 = x0 + handles[i * 2]; val y1 = y0 + handles[i * 2 + 1]
            val x2 = x3 - handles[j * 2]; val y2 = y3 - handles[j * 2 + 1]
            val reach = hypot(x1 - x0, y1 - y0) + hypot(x2 - x1, y2 - y1) + hypot(x3 - x2, y3 - y2)
            val steps = ceil(reach / 2f).toInt().coerceIn(4, 1024)
            for (step in 1..steps) {
                val t = step.toFloat() / steps; val u = 1f - t
                out += u * u * u * x0 + 3f * u * u * t * x1 + 3f * u * t * t * x2 + t * t * t * x3
                out += u * u * u * y0 + 3f * u * u * t * y1 + 3f * u * t * t * y2 + t * t * t * y3
            }
        }
        return out.toFloatArray()
    }

    /** Straight segments ([smooth] false) or a Catmull–Rom spline through [points]. */
    fun through(points: FloatArray, smooth: Boolean, closed: Boolean): FloatArray {
        require(points.size >= 4 && points.size % 2 == 0) { "A figure needs two points" }
        return RulerGeometry.polyline(RulerShape.Path(id = "", points = points.toList(), closed = closed,
            kind = if (smooth) RulerPathKind.CURVE else RulerPathKind.POLYLINE), 1f, 1f)
    }

    /**
     * The inside of the closed [outline] on a [width] × [height] page: its bounds (left, top, right,
     * bottom) and coverage 0..255 within them, anti-aliased by sampling each pixel [samples]² times.
     * Null when it covers no pixel.
     */
    fun fillCoverage(outline: FloatArray, width: Int, height: Int, samples: Int = 4): Pair<IntArray, ByteArray>? {
        if (outline.size < 6) return null
        var left = Float.MAX_VALUE; var top = Float.MAX_VALUE; var right = -Float.MAX_VALUE; var bottom = -Float.MAX_VALUE
        for (i in 0 until outline.size / 2) {
            left = min(left, outline[i * 2]); right = max(right, outline[i * 2])
            top = min(top, outline[i * 2 + 1]); bottom = max(bottom, outline[i * 2 + 1])
        }
        val l = kotlin.math.floor(left).toInt().coerceIn(0, width); val t = kotlin.math.floor(top).toInt().coerceIn(0, height)
        val r = ceil(right).toInt().coerceIn(l, width); val b = ceil(bottom).toInt().coerceIn(t, height)
        if (r <= l || b <= t) return null
        val w = r - l; val h = b - t
        // Large figures sample less, so a page-sized fill stays quick.
        val n = if (w.toLong() * h > 1_000_000L) 2 else samples.coerceIn(1, 8)
        val xs = FloatArray(outline.size / 2) { (outline[it * 2] - l) * n }
        val ys = FloatArray(outline.size / 2) { (outline[it * 2 + 1] - t) * n }
        val fine = app.inkloom.engine.v5.fill.PolygonMask.rasterize(xs, ys, w * n, h * n)
        val coverage = ByteArray(w * h)
        val full = n * n
        var any = false
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            for (sy in 0 until n) {
                val row = (y * n + sy) * w * n + x * n
                for (sx in 0 until n) if (fine[row + sx].toInt() != 0) sum++
            }
            if (sum > 0) { any = true; coverage[y * w + x] = (sum * 255 / full).toByte() }
        }
        return if (any) intArrayOf(l, t, r, b) to coverage else null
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
