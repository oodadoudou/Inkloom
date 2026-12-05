package app.inkloom.document

import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot

private typealias Point = Pair<Float, Float>

/**
 * CSP's Cut frame border: a frame of any shape is cut in two along a drawn line, straight or
 * freehand, leaving a gutter between the pieces. The line is extended at both ends so it always
 * runs through the frame's edge; the part of it inside the frame is the cut.
 */
object FrameCut {
    /** Where a line crosses the outline: [at] along the line (segment index + fraction), [edge] and [along] on the outline. */
    private class Crossing(val at: Float, val edge: Int, val along: Float, val point: Point)

    /**
     * The two pieces of [frame] cut along [path] (page fractions) with [gutter] page units between
     * them; the first keeps the frame's ID. Null when the line does not cut through the frame.
     */
    fun split(frame: ComicFrame, path: List<Pair<Float, Float>>, gutter: Float, pageWidth: Float, pageHeight: Float): List<ComicFrame>? {
        val outline = FrameShapes.corners(frame, pageWidth, pageHeight)
        val line = FrameShapes.simplifyOpen(path.map { (x, y) -> x * pageWidth to y * pageHeight }, .5f)
        if (line.size < 2 || length(line) < 1f) return null
        val reach = 2f * (pageWidth + pageHeight)
        val extended = extended(line, reach)
        // The user's line runs from 1 to line.size along the extended one.
        val range = 1f to line.size.toFloat()
        val pieces = if (gutter <= 0f) cut(outline, extended, range) else {
            val positive = cut(outline, offset(extended, gutter / 2f), range)?.first
            val negative = cut(outline, offset(extended, -gutter / 2f), range)?.second
            if (positive == null || negative == null) null else positive to negative
        } ?: return null
        if (listOf(pieces.first, pieces.second).any { it.size < 3 || abs(FrameShapes.area(it)) < 4f }) return null
        fun frameOf(points: List<Point>, id: String) = ComicFrame(id, points.flatMap { (x, y) -> listOf(x / pageWidth, y / pageHeight) }, frame.rough)
        return listOf(frameOf(pieces.first, frame.id), frameOf(pieces.second, UUID.randomUUID().toString()))
    }

    /**
     * The outline cut by [line]: the piece on the positive-normal side of the line first. The cut is
     * the stretch of line inside the outline that overlaps [range] the most.
     */
    private fun cut(outline: List<Point>, line: List<Point>, range: Pair<Float, Float>): Pair<List<Point>, List<Point>>? {
        val crossings = crossings(outline, line)
        if (crossings.size < 2 || crossings.size % 2 != 0) return null
        val pair = crossings.chunked(2).maxByOrNull { (enter, exit) ->
            minOf(exit.at, range.second) - maxOf(enter.at, range.first)
        } ?: return null
        val (enter, exit) = pair
        if (minOf(exit.at, range.second) - maxOf(enter.at, range.first) < 0f) return null
        val inside = listOf(enter.point) + line.indices.filter { it > enter.at && it < exit.at }.map { line[it] } + listOf(exit.point)
        val first = inside + walk(outline, exit, enter)
        val second = inside.asReversed() + walk(outline, enter, exit)
        val probe = sideProbe(inside)
        return if (PolygonUnion.contains(first.map { ShapeVertex(it.first, it.second) }, ShapeVertex(probe.first, probe.second))) first to second else second to first
    }

    /** Outline corners met going forwards from [from] to [to]. */
    private fun walk(outline: List<Point>, from: Crossing, to: Crossing): List<Point> {
        if (from.edge == to.edge && to.along > from.along) return emptyList()
        val out = ArrayList<Point>()
        var i = (from.edge + 1) % outline.size
        while (true) {
            out += outline[i]
            if (i == to.edge) break
            i = (i + 1) % outline.size
        }
        return out
    }

    /** A point just off the middle of the cut on its positive-normal side. */
    private fun sideProbe(cut: List<Point>): Point {
        var remaining = length(cut) / 2f
        for (i in 0 until cut.lastIndex) {
            val a = cut[i]; val b = cut[i + 1]
            val segment = hypot(b.first - a.first, b.second - a.second)
            if (segment >= remaining || i == cut.lastIndex - 1) {
                val t = if (segment < 1e-6f) 0f else (remaining / segment).coerceIn(0f, 1f)
                val nx = -(b.second - a.second) / segment.coerceAtLeast(1e-6f); val ny = (b.first - a.first) / segment.coerceAtLeast(1e-6f)
                return a.first + (b.first - a.first) * t + nx * .25f to a.second + (b.second - a.second) * t + ny * .25f
            }
            remaining -= segment
        }
        return cut.first()
    }

    private fun crossings(outline: List<Point>, line: List<Point>): List<Crossing> {
        val found = ArrayList<Crossing>()
        for (s in 0 until line.lastIndex) for (e in outline.indices) {
            val p = line[s]; val q = line[s + 1]; val r = outline[e]; val o = outline[(e + 1) % outline.size]
            val rx = q.first - p.first; val ry = q.second - p.second; val sx = o.first - r.first; val sy = o.second - r.second
            val denominator = rx * sy - ry * sx
            if (abs(denominator) < 1e-9f) continue
            val t = ((r.first - p.first) * sy - (r.second - p.second) * sx) / denominator
            val u = ((r.first - p.first) * ry - (r.second - p.second) * rx) / denominator
            if (t < 0f || t >= 1f || u < 0f || u >= 1f) continue
            found += Crossing(s + t, e, u, p.first + rx * t to p.second + ry * t)
        }
        return found.sortedBy { it.at }
    }

    /** The line lengthened by [reach] at both ends along its end directions. */
    private fun extended(line: List<Point>, reach: Float): List<Point> {
        fun beyond(from: Point, to: Point): Point {
            val length = hypot(to.first - from.first, to.second - from.second).coerceAtLeast(1e-6f)
            return to.first + (to.first - from.first) / length * reach to to.second + (to.second - from.second) / length * reach
        }
        return listOf(beyond(line[1], line[0])) + line + listOf(beyond(line[line.lastIndex - 1], line.last()))
    }

    /** The line moved [distance] along its normals, corners mitred (limited). */
    private fun offset(line: List<Point>, distance: Float): List<Point> = line.indices.map { i ->
        val before = if (i > 0) normal(line[i - 1], line[i]) else null
        val after = if (i < line.lastIndex) normal(line[i], line[i + 1]) else null
        val n = when {
            before == null -> after!!
            after == null -> before
            else -> {
                val sx = before.first + after.first; val sy = before.second + after.second
                val length = hypot(sx, sy)
                if (length < 1e-3f) after else {
                    val cos = ((sx * before.first + sy * before.second) / length).coerceAtLeast(.25f)
                    sx / length / cos to sy / length / cos
                }
            }
        }
        line[i].first + n.first * distance to line[i].second + n.second * distance
    }

    private fun normal(a: Point, b: Point): Point {
        val length = hypot(b.first - a.first, b.second - a.second).coerceAtLeast(1e-6f)
        return -(b.second - a.second) / length to (b.first - a.first) / length
    }

    private fun length(line: List<Point>): Float = (0 until line.lastIndex).sumOf { i ->
        hypot(line[i + 1].first - line[i].first, line[i + 1].second - line[i].second).toDouble()
    }.toFloat()
}
