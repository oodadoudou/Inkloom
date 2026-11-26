package app.inkloom.engine.v5.runtime

import kotlin.math.abs
import kotlin.math.hypot

/**
 * A held stroke of straight segments: an open polyline, or a closed triangle, rectangle or other
 * polygon. Handles are its corners; a rectangle stays a rectangle when a corner is dragged.
 */
data class HeldPolyline(
    val points: List<Pair<Float, Float>>,
    override val closed: Boolean,
    override val kind: StrokeRegularizer.Kind = StrokeRegularizer.Kind.POLYLINE,
) : HeldShape {
    init { require(points.size >= 2) { "A polyline needs two points" } }

    private val path: List<Pair<Float, Float>> get() = if (closed) points + points.first() else points

    /** Distance along the path at each point of [path]. */
    private fun distances(): FloatArray {
        val p = path
        return FloatArray(p.size).also { d -> for (i in 1 until p.size) d[i] = d[i - 1] + hypot(p[i].first - p[i - 1].first, p[i].second - p[i - 1].second) }
    }

    override fun point(t: Float): Pair<Float, Float> {
        val p = path; val d = distances()
        val target = t.coerceIn(0f, 1f) * d.last()
        var i = 1
        while (i < d.lastIndex && d[i] < target) i++
        val span = (d[i] - d[i - 1]).coerceAtLeast(1e-6f)
        val f = ((target - d[i - 1]) / span).coerceIn(0f, 1f)
        return p[i - 1].first + (p[i].first - p[i - 1].first) * f to p[i - 1].second + (p[i].second - p[i - 1].second) * f
    }

    /** Every corner gets a sample of its own, so brushes and pixel pens never round it off. */
    override fun sampleTimes(count: Int): List<Float> {
        val d = distances(); val total = d.last().coerceAtLeast(1e-6f)
        return (super.sampleTimes(count) + d.map { it / total }).map { it.coerceIn(0f, 1f) }.distinct().sorted()
    }

    override fun handles() = points

    override fun withHandle(index: Int, x: Float, y: Float): HeldShape {
        if (kind == StrokeRegularizer.Kind.RECTANGLE && points.size == 4) return rectangleWithCorner(index, x, y)
        return copy(points = points.mapIndexed { i, p -> if (i == index) x to y else p })
    }

    override fun transformed(ox: Float, oy: Float, c: Float, s: Float) = copy(points = points.map { (x, y) ->
        val dx = x - ox; val dy = y - oy
        ox + c * dx - s * dy to oy + s * dx + c * dy
    })

    /** The corner moves; the opposite corner and the sides' directions stay. */
    private fun rectangleWithCorner(index: Int, x: Float, y: Float): HeldPolyline {
        val o = points[(index + 2) % 4]
        val side = points[1].let { (bx, by) -> (bx - points[0].first) to (by - points[0].second) }
        val length = hypot(side.first, side.second).coerceAtLeast(1e-6f)
        val ux = side.first / length; val uy = side.second / length
        val du = (x - o.first) * ux + (y - o.second) * uy
        val dv = -(x - o.first) * uy + (y - o.second) * ux
        val alongU = o.first + du * ux to o.second + du * uy
        val alongV = o.first - dv * uy to o.second + dv * ux
        // The neighbour after the moved corner keeps the side it was on.
        val next = points[(index + 1) % 4]
        val nextOnU = abs((next.first - o.first) * ux + (next.second - o.second) * uy) >=
            abs(-(next.first - o.first) * uy + (next.second - o.second) * ux)
        val corners = points.toMutableList()
        corners[index] = x to y
        corners[(index + 1) % 4] = if (nextOnU) alongU else alongV
        corners[(index + 3) % 4] = if (nextOnU) alongV else alongU
        return copy(points = corners)
    }
}
