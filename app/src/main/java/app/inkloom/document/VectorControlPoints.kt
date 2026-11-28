package app.inkloom.document

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max

/**
 * CSP's Correct line > Control point on a vector line: add, delete, switch corner, split and line
 * width at a control point. A line keeps the control points a user edits ([VectorStroke.controls],
 * fractions of its length, both ends implied) and which of them are corners; a line never edited
 * this way derives its control points from its shape. Positions are frame pixels.
 */
object VectorControlPoints {
    /** Spacing of the samples a rebuilt curve gets, in pixels. */
    private const val STEP = 2f
    private const val SAME = 1e-3f

    /** The control point indices of a line that keeps its own, ends included; null for a derived line. */
    fun explicitIndices(stroke: VectorStroke, frame: VectorFrame): IntArray? {
        val fractions = stroke.controls ?: return null
        val line = PixelLine(stroke, frame)
        if (line.count < 2) return IntArray(line.count) { it }
        val total = line.arc[line.count - 1]
        val indices = sortedSetOf(0, line.count - 1)
        fractions.forEach { fraction -> indices += nearestArc(line, fraction * total) }
        return indices.toIntArray()
    }

    /** Whether the control point at [index] of [stroke] is a corner. */
    fun isCorner(stroke: VectorStroke, frame: VectorFrame, index: Int): Boolean {
        val corners = stroke.corners ?: return false
        val line = PixelLine(stroke, frame)
        val fraction = fraction(line, index)
        return corners.any { abs(it - fraction) < SAME }
    }

    /** A control point added where (px, py) touches a line within [reach]; the line's shape stays. */
    fun add(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, reach: Float): VectorLayerContent {
        var best: Triple<Int, Int, Float>? = null; var bestDistance = reach
        content.strokes.forEachIndexed { s, stroke ->
            val line = PixelLine(stroke, frame)
            for (i in 0 until line.count - 1) {
                val (d, t) = projection(px, py, line.x[i], line.y[i], line.x[i + 1], line.y[i + 1])
                if (d <= bestDistance) { bestDistance = d; best = Triple(s, i, t) }
            }
        }
        val (strokeIndex, segment, t) = best ?: return content
        val stroke = content.strokes[strokeIndex]
        val line = PixelLine(stroke, frame)
        val controls = controlIndices(stroke, frame).toMutableList()
        val corners = cornerIndices(stroke, frame, controls)
        val inserted = when {
            t <= SAME -> segment
            t >= 1f - SAME -> segment + 1
            else -> -1
        }
        val edited = if (inserted >= 0) Edited(line.x.toList(), line.y.toList(), pressures(stroke), controls.map { it }, corners)
        else {
            val at = segment + 1
            val xs = line.x.toMutableList().apply { add(at, line.x[segment] + (line.x[segment + 1] - line.x[segment]) * t) }
            val ys = line.y.toMutableList().apply { add(at, line.y[segment] + (line.y[segment + 1] - line.y[segment]) * t) }
            val ps = pressures(stroke).toMutableList().apply { add(at, stroke.pressure(segment) + (stroke.pressure(segment + 1) - stroke.pressure(segment)) * t) }
            Edited(xs, ys, ps, controls.map { if (it >= at) it + 1 else it }, corners.map { if (it >= at) it + 1 else it }.toSet())
        }
        val index = if (inserted >= 0) inserted else segment + 1
        if (index in edited.controls) return content
        return replaced(content, strokeIndex, edited.copy(controls = (edited.controls + index).sorted()).build(stroke, frame))
    }

    /**
     * Deletes the control point nearest (px, py) within [reach]. The line runs on through the points
     * beside it; an end point shortens the line to the next one; a line left with one point goes.
     */
    fun delete(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, reach: Float): VectorLayerContent {
        val (strokeIndex, point) = VectorLineShape.nearestControlPoint(content, frame, px, py, reach) ?: return content
        val stroke = content.strokes[strokeIndex]
        val controls = controlIndices(stroke, frame)
        if (controls.size <= 2) return content.copy(strokes = content.strokes.filterIndexed { i, _ -> i != strokeIndex })
        val at = controls.indexOf(point)
        val base = Edited.of(stroke, frame, controls)
        val edited = when (at) {
            0 -> base.trimmed(controls[1], base.xs.size - 1)
            controls.lastIndex -> base.trimmed(0, controls[controls.lastIndex - 1])
            else -> base.copy(controls = base.controls - point, corners = base.corners - point)
                .rebuilt(controls[at - 1], controls[at + 1], smooth = true)
        }
        return replaced(content, strokeIndex, edited.build(stroke, frame))
    }

    /** Turns the control point nearest (px, py) from a curve into a corner, or back. */
    fun switchCorner(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, reach: Float): VectorLayerContent {
        val (strokeIndex, point) = VectorLineShape.nearestControlPoint(content, frame, px, py, reach) ?: return content
        val stroke = content.strokes[strokeIndex]
        val controls = controlIndices(stroke, frame)
        val at = controls.indexOf(point)
        if (at <= 0 || at >= controls.lastIndex) return content
        val base = Edited.of(stroke, frame, controls)
        val corner = point !in base.corners
        val marked = base.copy(corners = if (corner) base.corners + point else base.corners - point)
        // The two spans beside the point become straight (a corner) or one curve through it.
        val edited = marked.rebuilt(point, controls[at + 1], smooth = !corner).rebuilt(controls[at - 1], point, smooth = !corner)
        return replaced(content, strokeIndex, edited.build(stroke, frame))
    }

    /** Cuts the line in two at the control point nearest (px, py); both halves keep the point. */
    fun split(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, reach: Float): VectorLayerContent {
        val (strokeIndex, point) = VectorLineShape.nearestControlPoint(content, frame, px, py, reach) ?: return content
        val stroke = content.strokes[strokeIndex]
        if (point <= 0 || point >= stroke.pointCount - 1) return content
        val base = Edited.of(stroke, frame, controlIndices(stroke, frame))
        val cut = fraction(PixelLine(stroke, frame), point)
        val first = base.trimmed(0, point).build(stroke.copy(opacityStops = VectorLineOpacity.part(stroke.opacityStops, 0f, cut)), frame)
        val second = base.trimmed(point, base.xs.size - 1).build(stroke.copy(id = java.util.UUID.randomUUID().toString(),
            opacityStops = VectorLineOpacity.part(stroke.opacityStops, cut, 1f)), frame)
        return content.copy(strokes = content.strokes.flatMapIndexed { i, it -> if (i == strokeIndex) listOf(first, second) else listOf(it) })
    }

    /**
     * Control point's Adjust line width: the width at the control point nearest the gesture's start
     * grows as the pen moves right and shrinks as it moves left, fading out to the points beside it.
     */
    fun width(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float): VectorLayerContent {
        val (strokeIndex, point) = VectorLineShape.nearestControlPoint(content, frame, path.x(0), path.y(0), reach) ?: return content
        val dx = path.x(path.count - 1) - path.x(0)
        if (dx == 0f) return content
        val factor = exp(dx / WIDTH_PIXELS_PER_E)
        val stroke = content.strokes[strokeIndex]
        val line = PixelLine(stroke, frame)
        val controls = controlIndices(stroke, frame)
        val at = controls.indexOf(point)
        val widths = FloatArray(line.count) { i -> line.width[i] * factor.toDouble().let { Math.pow(it, falloff(line, controls, at, i).toDouble()) }.toFloat() }
        return replaced(content, strokeIndex, VectorWidths.withWidths(line, widths))
    }

    /**
     * Control point's Adjust opacity: the opacity at the control point nearest the gesture's start
     * rises as the pen moves right and falls as it moves left, changing evenly to the points beside it.
     */
    fun opacity(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float): VectorLayerContent {
        val (strokeIndex, point) = VectorLineShape.nearestControlPoint(content, frame, path.x(0), path.y(0), reach) ?: return content
        val dx = path.x(path.count - 1) - path.x(0)
        if (dx == 0f) return content
        val stroke = content.strokes[strokeIndex]
        val line = PixelLine(stroke, frame)
        val controls = controlIndices(stroke, frame)
        val at = controls.indexOf(point)
        val fraction = fraction(line, point)
        val before = controls.getOrNull(at - 1)?.let { fraction(line, it) }
        val after = controls.getOrNull(at + 1)?.let { fraction(line, it) }
        val current = VectorLineOpacity.at(stroke.opacityStops, fraction)
        val target = (current + dx / OPACITY_PIXELS_PER_FULL).coerceIn(0f, 1f)
        // The points beside keep the opacity they have; between them the new value takes over.
        val kept = stroke.opacityStops.orEmpty().chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }
            .filter { (f, _) -> (before != null && f < before) || (after != null && f > after) }
        val stops = (kept + listOfNotNull(
            before?.let { it to VectorLineOpacity.at(stroke.opacityStops, it) },
            fraction to target,
            after?.let { it to VectorLineOpacity.at(stroke.opacityStops, it) },
        )).distinctBy { it.first }.sortedBy { it.first }
        return replaced(content, strokeIndex, stroke.copy(opacityStops = stops.flatMap { listOf(it.first, it.second) }))
    }

    private const val OPACITY_PIXELS_PER_FULL = 200f

    /** How strongly point [i] follows control point number [at]: 1 there, easing to 0 at the control points beside it. */
    internal fun falloff(line: PixelLine, controls: IntArray, at: Int, i: Int): Float {
        val point = controls[at]
        if (i == point) return 1f
        val from = if (i < point) controls.getOrNull(at - 1) ?: return 0f else point
        val to = if (i < point) point else controls.getOrNull(at + 1) ?: return 0f
        if (i < from || i > to) return 0f
        val span = line.arc[to] - line.arc[from]
        val t = if (span <= 1e-6f) 0f else (line.arc[i] - line.arc[from]) / span
        val s = if (i < point) t else 1f - t
        return s * s * (3f - 2f * s)
    }

    private const val WIDTH_PIXELS_PER_E = 60f

    private fun controlIndices(stroke: VectorStroke, frame: VectorFrame): IntArray = VectorLineShape.controlPoints(stroke, frame)

    private fun cornerIndices(stroke: VectorStroke, frame: VectorFrame, controls: List<Int>): Set<Int> =
        controls.filterTo(hashSetOf()) { isCorner(stroke, frame, it) }

    private fun pressures(stroke: VectorStroke) = List(stroke.pointCount) { stroke.pressure(it) }

    private fun fraction(line: PixelLine, index: Int): Float {
        val total = line.arc[line.count - 1]
        return if (total <= 1e-6f) 0f else line.arc[index] / total
    }

    private fun nearestArc(line: PixelLine, arc: Float): Int = (0 until line.count).minBy { abs(line.arc[it] - arc) }

    /** Distance from (px, py) to segment a–b and how far along it the nearest spot is. */
    private fun projection(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Pair<Float, Float> {
        val vx = bx - ax; val vy = by - ay
        val length = vx * vx + vy * vy
        val t = if (length <= 1e-12f) 0f else (((px - ax) * vx + (py - ay) * vy) / length).coerceIn(0f, 1f)
        return hypot(px - (ax + vx * t), py - (ay + vy * t)) to t
    }

    private fun replaced(content: VectorLayerContent, index: Int, stroke: VectorStroke) =
        content.copy(strokes = content.strokes.mapIndexed { i, it -> if (i == index) stroke else it })

    /** A line being edited: pixel positions, pressures, and its control and corner point indices. */
    private data class Edited(val xs: List<Float>, val ys: List<Float>, val ps: List<Float>, val controls: List<Int>, val corners: Set<Int>) {
        /** The points from [from] to [to] only, the control points among them kept. */
        fun trimmed(from: Int, to: Int) = Edited(xs.subList(from, to + 1), ys.subList(from, to + 1), ps.subList(from, to + 1),
            controls.filter { it in from..to }.map { it - from }, corners.filter { it in from..to }.mapTo(hashSetOf()) { it - from })

        /**
         * The span between neighbouring control points [from] and [to] drawn again: straight, or as a
         * curve through the control points around it (Catmull–Rom), a corner ending the curve there.
         * The points after the span shift by the change in count.
         */
        fun rebuilt(from: Int, to: Int, smooth: Boolean): Edited {
            val c = controls.sorted()
            val a = c.indexOf(from); val b = c.indexOf(to)
            if (a < 0 || b != a + 1) return this
            val p1 = xs[from] to ys[from]; val p2 = xs[to] to ys[to]
            val p0 = c.getOrNull(a - 1)?.takeIf { from !in corners }?.let { xs[it] to ys[it] } ?: p1
            val p3 = c.getOrNull(b + 1)?.takeIf { to !in corners }?.let { xs[it] to ys[it] } ?: p2
            val steps = max(1, ceil(hypot(p2.first - p1.first, p2.second - p1.second) / STEP).toInt()).coerceAtMost(2000)
            val samples = (1 until steps).map { s ->
                val t = s.toFloat() / steps
                if (smooth) catmull(p0, p1, p2, p3, t) else (p1.first + (p2.first - p1.first) * t) to (p1.second + (p2.second - p1.second) * t)
            }
            val pressureFrom = ps[from]; val pressureTo = ps[to]
            val newXs = xs.subList(0, from + 1) + samples.map { it.first } + xs.subList(to, xs.size)
            val newYs = ys.subList(0, from + 1) + samples.map { it.second } + ys.subList(to, ys.size)
            val newPs = ps.subList(0, from + 1) + samples.indices.map { i -> pressureFrom + (pressureTo - pressureFrom) * (i + 1f) / steps } +
                ps.subList(to, ps.size)
            val shift = samples.size - (to - from - 1)
            fun moved(index: Int) = if (index >= to) index + shift else index
            return Edited(newXs, newYs, newPs, controls.map(::moved), corners.mapTo(hashSetOf(), ::moved))
        }

        fun build(stroke: VectorStroke, frame: VectorFrame): VectorStroke {
            val points = ArrayList<Float>(xs.size * 3)
            for (i in xs.indices) { points += frame.pageX(xs[i]); points += frame.pageY(ys[i]); points += ps[i].coerceIn(0f, 1f) }
            if (points.size < 3) return stroke
            val built = stroke.copy(points = points)
            val line = PixelLine(built, frame)
            val total = line.arc[line.count - 1]
            fun fraction(i: Int) = if (total <= 1e-6f) 0f else line.arc[i.coerceIn(0, line.count - 1)] / total
            val inner = controls.filter { it in 1 until xs.size - 1 }
            return built.copy(controls = inner.map(::fraction), corners = corners.filter { it in 1 until xs.size - 1 }.map(::fraction).ifEmpty { null })
        }

        companion object {
            fun of(stroke: VectorStroke, frame: VectorFrame, controls: IntArray): Edited {
                val line = PixelLine(stroke, frame)
                return Edited(line.x.toList(), line.y.toList(), List(stroke.pointCount) { stroke.pressure(it) }, controls.toList(),
                    controls.filterTo(hashSetOf()) { isCorner(stroke, frame, it) })
            }
        }

        private fun catmull(p0: Pair<Float, Float>, p1: Pair<Float, Float>, p2: Pair<Float, Float>, p3: Pair<Float, Float>, t: Float): Pair<Float, Float> {
            fun c(a: Float, b: Float, c: Float, d: Float) = .5f * (2f * b + (-a + c) * t + (2f * a - 5f * b + 4f * c - d) * t * t + (-a + 3f * b - 3f * c + d) * t * t * t)
            return c(p0.first, p1.first, p2.first, p3.first) to c(p0.second, p1.second, p2.second, p3.second)
        }
    }
}
