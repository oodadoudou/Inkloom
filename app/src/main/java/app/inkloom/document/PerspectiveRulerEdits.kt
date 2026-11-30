package app.inkloom.document

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** CSP's perspective ruler sub tool processes. */
enum class PerspectiveProcess { ADD_VANISHING_POINT, DELETE_VANISHING_POINT, ADD_GUIDE, DELETE_GUIDE, FIX_VANISHING_POINT, INFINITIZE }

/** A vanishing point, or one of its guides when [guide] is 0 or more. */
data class PerspectiveHit(val point: Int, val guide: Int = -1)

/**
 * The perspective ruler's edits. Positions are page fractions; [width] and [height] are the page in
 * pixels, so angles and distances are measured as they look.
 */
object PerspectiveRulerEdits {
    const val MAX_POINTS = 3

    private data class Point(val x: Float, val y: Float, val snap: Boolean, val fixed: Boolean, val guides: List<Float>, val infinite: Boolean)

    private fun PerspectiveRuler.points() = (0 until count).map { Point(x(it), y(it), snap[it], fixed[it], guidesOf(it), isInfinite(it)) }

    private fun PerspectiveRuler.with(points: List<Point>): PerspectiveRuler? = if (points.isEmpty()) null else copy(
        vanishingPoints = points.flatMap { listOf(it.x, it.y) }, snap = points.map { it.snap }, fixed = points.map { it.fixed },
        guides = points.map { it.guides }, infinite = points.map { it.infinite })

    /**
     * Add vanishing point: two guides drawn on the canvas, each x1, y1, x2, y2; the point is where
     * they meet, or at infinity when they are parallel. Adding to a ruler turns 1-point into 2-point
     * and 2-point into 3-point; a ruler with three points stays as it is. No ruler makes a new one.
     */
    fun addVanishingPoint(ruler: PerspectiveRuler?, first: FloatArray, second: FloatArray, width: Float, height: Float): PerspectiveRuler? {
        if (ruler != null && ruler.count >= MAX_POINTS) return ruler
        val ax = first[0] * width; val ay = first[1] * height; val adx = (first[2] - first[0]) * width; val ady = (first[3] - first[1]) * height
        val bx = second[0] * width; val by = second[1] * height; val bdx = (second[2] - second[0]) * width; val bdy = (second[3] - second[1]) * height
        if (hypot(adx, ady) < 1e-3f || hypot(bdx, bdy) < 1e-3f) return ruler
        val cross = adx * bdy - ady * bdx
        val parallel = abs(cross) / (hypot(adx, ady) * hypot(bdx, bdy)) < 1e-3f
        val point = if (parallel) {
            val length = hypot(adx, ady)
            Point(adx / length / width, ady / length / height, true, false, listOf(first[0], first[1], second[0], second[1]), true)
        } else {
            val t = ((bx - ax) * bdy - (by - ay) * bdx) / cross
            val px = (ax + adx * t) / width; val py = (ay + ady * t) / height
            Point(px, py, true, false, farEnd(first, px, py, width, height) + farEnd(second, px, py, width, height), false)
        }
        return (ruler ?: return PerspectiveRuler(listOf(point.x, point.y), guides = listOf(point.guides), infinite = listOf(point.infinite)))
            .let { it.with(it.points() + point) }
    }

    /** Delete vanishing point: the last point removes the ruler. */
    fun deleteVanishingPoint(ruler: PerspectiveRuler, index: Int): PerspectiveRuler? =
        if (index !in 0 until ruler.count) ruler else ruler.with(ruler.points().filterIndexed { i, _ -> i != index })

    /** Add guide: a line drawn towards a vanishing point becomes one of that point's guides. */
    fun addGuide(ruler: PerspectiveRuler, x1: Float, y1: Float, x2: Float, y2: Float, width: Float, height: Float): PerspectiveRuler {
        val dx = (x2 - x1) * width; val dy = (y2 - y1) * height
        if (hypot(dx, dy) < 1e-3f) return ruler
        val mx = (x1 + x2) / 2f * width; val my = (y1 + y2) / 2f * height
        val nearest = (0 until ruler.count).minBy { i ->
            val (vx, vy) = if (ruler.isInfinite(i)) ruler.x(i) * width to ruler.y(i) * height else ruler.x(i) * width - mx to ruler.y(i) * height - my
            angleBetween(dx, dy, vx, vy)
        }
        val anchor = if (ruler.isInfinite(nearest)) listOf(x1, y1) else farEnd(floatArrayOf(x1, y1, x2, y2), ruler.x(nearest), ruler.y(nearest), width, height)
        return ruler.with(ruler.points().mapIndexed { i, p -> if (i == nearest) p.copy(guides = p.guides + anchor) else p })!!
    }

    fun deleteGuide(ruler: PerspectiveRuler, point: Int, guide: Int): PerspectiveRuler =
        ruler.with(ruler.points().mapIndexed { i, p ->
            if (i != point || guide !in 0 until p.guides.size / 2) p else p.copy(guides = p.guides.filterIndexed { k, _ -> k / 2 != guide })
        })!!

    /** Fix vanishing point: a fixed point stays where it is; the same process frees it again. */
    fun toggleFixed(ruler: PerspectiveRuler, point: Int): PerspectiveRuler =
        if (point !in 0 until ruler.count) ruler else ruler.copy(fixed = ruler.fixed.mapIndexed { i, f -> if (i == point) !f else f })

    /** Infinitize: the point goes to infinity in its direction from the page centre; its guides become parallel. */
    fun infinitize(ruler: PerspectiveRuler, point: Int, width: Float, height: Float): PerspectiveRuler {
        if (point !in 0 until ruler.count || ruler.isInfinite(point)) return ruler
        val dx = (ruler.x(point) - .5f) * width; val dy = (ruler.y(point) - .5f) * height
        val length = hypot(dx, dy).takeIf { it > 1e-3f } ?: return ruler
        return ruler.with(ruler.points().mapIndexed { i, p ->
            if (i != point) p else p.copy(x = dx / length / width, y = dy / length / height, infinite = true,
                guides = p.guides.ifEmpty { listOf(.5f, .5f) })
        })!!
    }

    /** Horizontalize eye level: the ruler turns about the middle of the eye level until it is level. */
    fun horizontalized(ruler: PerspectiveRuler, width: Float, height: Float): PerspectiveRuler {
        if (ruler.count < 2 || ruler.isInfinite(0) || ruler.isInfinite(1)) return ruler
        val dx = (ruler.x(1) - ruler.x(0)) * width; val dy = (ruler.y(1) - ruler.y(0)) * height
        val angle = atan2(dy, dx)
        val turn = -(if (abs(angle) > Math.PI / 2) angle - Math.PI.toFloat() * Math.signum(angle) else angle)
        if (abs(turn) < 1e-6f) return ruler
        val cx = (ruler.x(0) + ruler.x(1)) / 2f * width; val cy = (ruler.y(0) + ruler.y(1)) / 2f * height
        val c = cos(turn); val s = sin(turn)
        fun turned(x: Float, y: Float, direction: Boolean): Pair<Float, Float> {
            val px = if (direction) x * width else x * width - cx; val py = if (direction) y * height else y * height - cy
            val rx = px * c - py * s; val ry = px * s + py * c
            return if (direction) rx / width to ry / height else (rx + cx) / width to (ry + cy) / height
        }
        return ruler.with(ruler.points().map { p ->
            val (x, y) = turned(p.x, p.y, p.infinite)
            p.copy(x = x, y = y, guides = p.guides.chunked(2).flatMap { (gx, gy) -> turned(gx, gy, false).toList() })
        })!!
    }

    /** With Fix eye level, where a dragged point goes: along the eye level (the line through the first two points). */
    internal fun onEyeLevel(ruler: PerspectiveRuler, index: Int, x: Float, y: Float): Pair<Float, Float> {
        if (ruler.count == 1) return x to ruler.y(0)
        if (index > 1 || ruler.isInfinite(0) || ruler.isInfinite(1)) return x to y
        val ax = ruler.x(0); val ay = ruler.y(0); val bx = ruler.x(1); val by = ruler.y(1)
        val dx = bx - ax; val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared < 1e-12f) return x to y
        val t = ((x - ax) * dx + (y - ay) * dy) / lengthSquared
        return ax + dx * t to ay + dy * t
    }

    /** The vanishing point, else the guide, within [radius] pixels of (x, y) (page pixels). */
    fun hit(ruler: PerspectiveRuler, x: Float, y: Float, width: Float, height: Float, radius: Float): PerspectiveHit? {
        (0 until ruler.count).filterNot(ruler::isInfinite).firstOrNull { hypot(ruler.x(it) * width - x, ruler.y(it) * height - y) <= radius }
            ?.let { return PerspectiveHit(it) }
        var best: PerspectiveHit? = null; var bestDistance = radius
        for (i in 0 until ruler.count) for (g in 0 until ruler.guidesOf(i).size / 2) {
            val line = guideLine(ruler, i, g, width, height)
            val d = RulerGeometry.distance(RulerShape.Straight(x1 = line[0] / width, y1 = line[1] / height, x2 = line[2] / width, y2 = line[3] / height), x, y, width, height)
            if (d <= bestDistance) { bestDistance = d; best = PerspectiveHit(i, g) }
        }
        return best
    }

    /** Guide [guide] of point [point] in pixels: from its far end to the point, or through it in the point's direction. */
    fun guideLine(ruler: PerspectiveRuler, point: Int, guide: Int, width: Float, height: Float): FloatArray {
        val gx = ruler.guidesOf(point)[guide * 2] * width; val gy = ruler.guidesOf(point)[guide * 2 + 1] * height
        if (!ruler.isInfinite(point)) return floatArrayOf(gx, gy, ruler.x(point) * width, ruler.y(point) * height)
        val dx = ruler.x(point) * width; val dy = ruler.y(point) * height
        val length = hypot(dx, dy).coerceAtLeast(1e-6f); val reach = hypot(width, height) * .25f
        return floatArrayOf(gx - dx / length * reach, gy - dy / length * reach, gx + dx / length * reach, gy + dy / length * reach)
    }

    /**
     * Grid lines of [plane] in pixels (x1, y1, x2, y2 each). The planes use the ruler's axes: X is the
     * first point (level, for 1-point), Z the second (the single point, for 1-point) and Y the third
     * (upright, before 3-point). Lines run towards each axis through marks [ruler.gridSize] apart
     * along the other, from a grid origin at the page centre (the ground plane's below the eye level).
     */
    fun gridLines(ruler: PerspectiveRuler, plane: PerspectiveGridPlane, width: Float, height: Float): FloatArray {
        val axes = axes(ruler, width, height)
        val (a, b) = when (plane) { PerspectiveGridPlane.XY -> axes[0] to axes[1]; PerspectiveGridPlane.YZ -> axes[1] to axes[2]; PerspectiveGridPlane.XZ -> axes[0] to axes[2] }
        val eye = if (ruler.isInfinite(0)) height / 2f else ruler.y(0) * height
        val origin = if (plane == PerspectiveGridPlane.XZ) width / 2f to (eye + height) / 2f else width / 2f to height / 2f
        val gap = (ruler.gridSize.takeIf { it.isFinite() && it > 0f } ?: PerspectiveRuler.DEFAULT_GRID_SIZE) * width
        val reach = hypot(width, height) * 2f
        val out = ArrayList<Float>()
        fun family(from: Axis, along: Axis) {
            val (ux, uy) = along.directionFrom(origin.first, origin.second)
            for (k in -MARKS..MARKS) {
                val mx = origin.first + ux * gap * k; val my = origin.second + uy * gap * k
                val (dx, dy) = from.directionFrom(mx, my)
                if (from.at != null) { out += from.at.first; out += from.at.second } else { out += mx - dx * reach; out += my - dy * reach }
                out += mx + dx * if (from.at != null) -reach else reach; out += my + dy * if (from.at != null) -reach else reach
            }
        }
        family(a, b); family(b, a)
        return out.toFloatArray()
    }

    private const val MARKS = 20

    /** An axis: towards a vanishing point [at], or along a fixed [direction]. */
    private class Axis(val at: Pair<Float, Float>?, val direction: Pair<Float, Float>) {
        fun directionFrom(x: Float, y: Float): Pair<Float, Float> {
            if (at == null) return direction
            val dx = at.first - x; val dy = at.second - y; val length = hypot(dx, dy).coerceAtLeast(1e-6f)
            return dx / length to dy / length
        }
    }

    private fun axes(ruler: PerspectiveRuler, width: Float, height: Float): List<Axis> {
        fun axis(i: Int): Axis = if (ruler.isInfinite(i)) {
            val dx = ruler.x(i) * width; val dy = ruler.y(i) * height; val length = hypot(dx, dy).coerceAtLeast(1e-6f)
            Axis(null, dx / length to dy / length)
        } else Axis(ruler.x(i) * width to ruler.y(i) * height, 1f to 0f)
        val level = Axis(null, 1f to 0f); val upright = Axis(null, 0f to 1f)
        return when (ruler.count) {
            1 -> listOf(level, upright, axis(0))
            2 -> listOf(axis(0), upright, axis(1))
            else -> listOf(axis(0), axis(2), axis(1))
        }
    }

    /** The end of a drawn guide farther from the point (px, py), as x, y. */
    private fun farEnd(line: FloatArray, px: Float, py: Float, width: Float, height: Float): List<Float> {
        val first = hypot((line[0] - px) * width, (line[1] - py) * height)
        val second = hypot((line[2] - px) * width, (line[3] - py) * height)
        return if (first >= second) listOf(line[0], line[1]) else listOf(line[2], line[3])
    }

    private fun angleBetween(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val la = hypot(ax, ay); val lb = hypot(bx, by)
        if (la < 1e-6f || lb < 1e-6f) return Float.MAX_VALUE
        // A guide may be drawn either way along its line.
        return acos((abs(ax * bx + ay * by) / (la * lb)).coerceIn(0f, 1f))
    }
}
