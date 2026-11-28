package app.inkloom.document

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Correct line edits that change a vector line's shape: simplify, smooth and move control points. */
object VectorLineShape {
    /** Tolerance of the control points shown for a line, in pixels. */
    const val CONTROL_POINT_TOLERANCE = 2f

    /**
     * Ramer–Douglas–Peucker over the parts of [stroke] within [reach] pixels of [path]: points that
     * stray less than [tolerance] pixels from the simplified line, in position or width, are
     * dropped. Returns [stroke] itself when nothing is dropped.
     */
    fun simplify(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, reach: Float, tolerance: Float): VectorStroke {
        val line = PixelLine(stroke, frame)
        if (line.count < 3 || !path.boundsNear(line, reach)) return stroke
        val keep = BooleanArray(line.count) { true }
        var start = -1
        for (i in 0..line.count) {
            val under = i < line.count && path.distance(line.x[i], line.y[i]) <= reach
            if (under) { if (start < 0) start = i; continue }
            if (start >= 0) rdp(line, max(0, start - 1), minOf(line.count - 1, i), tolerance, keep)
            start = -1
        }
        if (keep.all { it }) return stroke
        return stroke.copy(points = (0 until line.count).filter { keep[it] }.flatMap { listOf(stroke.x(it), stroke.y(it), stroke.pressure(it)) })
    }

    /** The line's control points: the ones it keeps, else whole-line RDP indices at [tolerance] pixels; both ends always. */
    fun controlPoints(stroke: VectorStroke, frame: VectorFrame, tolerance: Float = CONTROL_POINT_TOLERANCE): IntArray {
        VectorControlPoints.explicitIndices(stroke, frame)?.let { return it }
        val line = PixelLine(stroke, frame)
        if (line.count < 3) return IntArray(line.count) { it }
        val keep = BooleanArray(line.count) { true }
        rdp(line, 0, line.count - 1, tolerance, keep)
        return (0 until line.count).filter { keep[it] }.toIntArray()
    }

    /** Clears [keep] for points between [first] and [last] that RDP drops at [tolerance]. */
    private fun rdp(line: PixelLine, first: Int, last: Int, tolerance: Float, keep: BooleanArray) {
        if (last - first < 2) return
        var worst = -1f; var worstIndex = -1
        val length = line.arc[last] - line.arc[first]
        for (i in first + 1 until last) {
            val shape = VectorEditMath.pointSegment(line.x[i], line.y[i], line.x[first], line.y[first], line.x[last], line.y[last])
            val t = if (length <= 1e-6f) 0f else (line.arc[i] - line.arc[first]) / length
            val width = abs(line.width[i] - (line.width[first] + (line.width[last] - line.width[first]) * t)) * .5f
            val deviation = max(shape, width)
            if (deviation > worst) { worst = deviation; worstIndex = i }
        }
        if (worst <= tolerance) { for (i in first + 1 until last) keep[i] = false; return }
        rdp(line, first, worstIndex, tolerance, keep)
        rdp(line, worstIndex, last, tolerance, keep)
    }

    /**
     * Relaxes the points of [stroke] near [path] towards their neighbours; [amount] from 0 to 1
     * sets how many passes run. Ends stay put. Returns [stroke] itself when nothing moves.
     */
    fun smooth(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, reach: Float, amount: Float): VectorStroke {
        val line = PixelLine(stroke, frame)
        if (line.count < 3 || reach <= 0f || !path.boundsNear(line, reach)) return stroke
        val weight = FloatArray(line.count) { i ->
            if (i == 0 || i == line.count - 1) 0f else (1f - path.distance(line.x[i], line.y[i]) / reach).coerceIn(0f, 1f)
        }
        if (weight.all { it == 0f }) return stroke
        val x = line.x.copyOf(); val y = line.y.copyOf()
        repeat(1 + (amount.coerceIn(0f, 1f) * 9f).roundToInt()) {
            val px = x.copyOf(); val py = y.copyOf()
            for (i in 1 until line.count - 1) {
                val w = .5f * weight[i]
                x[i] = px[i] + w * ((px[i - 1] + px[i + 1]) * .5f - px[i])
                y[i] = py[i] + w * ((py[i - 1] + py[i + 1]) * .5f - py[i])
            }
        }
        return stroke.copy(points = (0 until line.count).flatMap { listOf(frame.pageX(x[it]), frame.pageY(y[it]), stroke.pressure(it)) })
    }

    /** The line and control point index nearest (px, py) within [reach] pixels, or null. */
    fun nearestControlPoint(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, reach: Float): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null; var bestDistance = reach
        content.strokes.forEachIndexed { index, stroke ->
            val line = PixelLine(stroke, frame)
            if (line.x.min() - bestDistance > px || line.x.max() + bestDistance < px ||
                line.y.min() - bestDistance > py || line.y.max() + bestDistance < py) return@forEachIndexed
            controlPoints(stroke, frame).forEach { point ->
                val d = hypot(line.x[point] - px, line.y[point] - py)
                if (d <= bestDistance) { bestDistance = d; best = index to point }
            }
        }
        return best
    }

    /**
     * Drags the control point nearest the gesture's start to its end. The line between the
     * neighbouring control points follows with a smooth falloff, so it bends rather than spikes.
     */
    fun moveControlPoint(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float): VectorLayerContent {
        val (strokeIndex, point) = nearestControlPoint(content, frame, path.x(0), path.y(0), reach) ?: return content
        val dx = path.x(path.count - 1) - path.x(0); val dy = path.y(path.count - 1) - path.y(0)
        if (dx == 0f && dy == 0f) return content
        val stroke = content.strokes[strokeIndex]
        val line = PixelLine(stroke, frame)
        val controls = controlPoints(stroke, frame)
        val at = controls.indexOf(point)
        val previous = controls.getOrNull(at - 1); val next = controls.getOrNull(at + 1)
        fun weight(i: Int): Float {
            if (i == point) return 1f
            val (from, to) = if (i < point) (previous ?: return 0f) to point else point to (next ?: return 0f)
            if (i < from || i > to) return 0f
            val span = line.arc[to] - line.arc[from]
            val t = if (span <= 1e-6f) 0f else (line.arc[i] - line.arc[from]) / span
            val s = if (i < point) t else 1f - t
            return s * s * (3f - 2f * s)
        }
        val moved = stroke.copy(points = (0 until line.count).flatMap { i ->
            val w = weight(i)
            listOf(frame.pageX(line.x[i] + dx * w), frame.pageY(line.y[i] + dy * w), stroke.pressure(i))
        })
        return content.copy(strokes = content.strokes.mapIndexed { index, it -> if (index == strokeIndex) moved else it })
    }

    /**
     * CSP's Pinch vector line: the line nearest the gesture's start, within [reach], is pulled by its
     * touched spot along the drag. Points along the line within [range] (a fraction of its length)
     * follow, less the farther they are; [level] from 0 to 1 makes the pull narrower and sharper.
     * With [fixEnd] the line's ends stay where they are. Pen pressure drives the Pinch level, as
     * CSP's pressure on it: the drag's mean pressure scales [level] (a device without pressure gives 1).
     */
    fun pinch(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float, level: Float, range: Float, fixEnd: Boolean): VectorLayerContent {
        val px = path.x(0); val py = path.y(0)
        var best = -1; var bestDistance = reach
        content.strokes.forEachIndexed { index, stroke ->
            val d = PixelLine(stroke, frame).distance(px, py)
            if (d <= bestDistance) { bestDistance = d; best = index }
        }
        if (best < 0) return content
        val dx = path.x(path.count - 1) - px; val dy = path.y(path.count - 1) - py
        if (dx == 0f && dy == 0f) return content
        val stroke = content.strokes[best]
        val line = VectorWidths.densified(PixelLine(stroke, frame), 2f)
        if (line.count < 2) return content
        val touched = line.nearestIndex(px, py)
        val total = line.arc[line.count - 1].coerceAtLeast(1e-3f)
        val span = (range.coerceIn(.05f, 1f) * total).coerceAtLeast(1f)
        val pressure = (0 until path.count).map(path::pressure).average().toFloat().takeIf { it > 0f } ?: 1f
        val sharpness = .5f + (level * pressure.coerceIn(0f, 1f)).coerceIn(0f, 1f) * 2.5f
        fun weight(i: Int): Float {
            val along = abs(line.arc[i] - line.arc[touched]) / span
            if (along >= 1f) return 0f
            val s = 1f - along
            var w = Math.pow((s * s * (3f - 2f * s)).toDouble(), sharpness.toDouble()).toFloat()
            if (fixEnd) {
                // The pull fades to nothing at the nearer end, so both ends stay put.
                val toEnd = if (i <= touched) line.arc[i] / line.arc[touched].coerceAtLeast(1e-3f)
                    else (total - line.arc[i]) / (total - line.arc[touched]).coerceAtLeast(1e-3f)
                w *= toEnd.coerceIn(0f, 1f)
            }
            return w
        }
        val moved = line.stroke.copy(points = (0 until line.count).flatMap { i ->
            val w = weight(i)
            listOf(frame.pageX(line.x[i] + dx * w), frame.pageY(line.y[i] + dy * w), line.stroke.pressure(i))
        })
        return content.copy(strokes = content.strokes.mapIndexed { index, it -> if (index == best) moved else it })
    }
}
