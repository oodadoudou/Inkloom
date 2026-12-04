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
    /**
     * CSP's Simplify vector line under the gesture. Without [smoothCorner] the line's corners stay as
     * they are; with [convertCurve] the simplified stretch becomes a smooth curve through the points kept.
     */
    fun simplify(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, reach: Float, tolerance: Float,
                 smoothCorner: Boolean = true, convertCurve: Boolean = false): VectorStroke {
        val line = PixelLine(stroke, frame)
        if (line.count < 3 || !path.boundsNear(line, reach)) return stroke
        val keep = BooleanArray(line.count) { true }
        val corners = if (smoothCorner) BooleanArray(line.count) else corners(line, CORNER_SPAN)
        fun simplifyRun(first: Int, last: Int) {
            var from = first
            for (i in first + 1 until last) if (corners[i]) { rdp(line, from, i, tolerance, keep); from = i }
            rdp(line, from, last, tolerance, keep)
        }
        var start = -1
        for (i in 0..line.count) {
            val under = i < line.count && path.distance(line.x[i], line.y[i]) <= reach
            if (under) { if (start < 0) start = i; continue }
            if (start >= 0) simplifyRun(max(0, start - 1), minOf(line.count - 1, i))
            start = -1
        }
        if (keep.all { it }) return stroke
        if (convertCurve) return stroke.copy(points = curved(stroke, keep, corners))
        return stroke.copy(points = (0 until line.count).filter { keep[it] }.flatMap { listOf(stroke.x(it), stroke.y(it), stroke.pressure(it)) })
    }

    /** Whether [stroke] is shorter than [length] pixels and the gesture touches it (Delete short lines). */
    fun shortUnder(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, reach: Float, length: Float): Boolean {
        val line = PixelLine(stroke, frame)
        if (line.count == 0 || line.arc[line.count - 1] >= length || !path.boundsNear(line, reach)) return false
        return (0 until line.count).any { path.distance(line.x[it], line.y[it]) <= reach }
    }

    /** How far either side of a point its turn is measured, in pixels. */
    private const val CORNER_SPAN = 3f

    /** Points where the line turns by more than 50° over [span] pixels either side. */
    private fun corners(line: PixelLine, span: Float): BooleanArray {
        val out = BooleanArray(line.count)
        val arc = line.arc
        for (i in 1 until line.count - 1) {
            var a = i - 1; while (a > 0 && arc[i] - arc[a] < span) a--
            var b = i + 1; while (b < line.count - 1 && arc[b] - arc[i] < span) b++
            val ux = line.x[i] - line.x[a]; val uy = line.y[i] - line.y[a]
            val vx = line.x[b] - line.x[i]; val vy = line.y[b] - line.y[i]
            val lu = kotlin.math.hypot(ux, uy); val lv = kotlin.math.hypot(vx, vy)
            if (lu < 1e-3f || lv < 1e-3f) continue
            out[i] = (ux * vx + uy * vy) / (lu * lv) < kotlin.math.cos(Math.toRadians(50.0)).toFloat()
        }
        return out
    }

    /** Every point kept; each dropped one moved onto a Catmull-Rom curve through the kept points (corners stay sharp). */
    private fun curved(stroke: VectorStroke, keep: BooleanArray, corners: BooleanArray): List<Float> {
        val kept = keep.indices.filter { keep[it] }
        val out = ArrayList<Float>(stroke.pointCount * 3)
        fun dist(i: Int, j: Int) = kotlin.math.hypot(stroke.x(j) - stroke.x(i), stroke.y(j) - stroke.y(i))
        for (k in 0 until kept.size - 1) {
            val p1 = kept[k]; val p2 = kept[k + 1]
            val p0 = if (k > 0 && !corners[p1]) kept[k - 1] else p1
            val p3 = if (k + 2 < kept.size && !corners[p2]) kept[k + 2] else p2
            out += listOf(stroke.x(p1), stroke.y(p1), stroke.pressure(p1))
            var total = 0f; for (i in p1 until p2) total += dist(i, i + 1)
            var run = 0f
            for (i in p1 + 1 until p2) {
                run += dist(i - 1, i)
                val t = if (total <= 1e-6f) 0f else run / total
                fun cr(a: Float, b: Float, c: Float, d: Float) = .5f * (2f * b + (c - a) * t + (2f * a - 5f * b + 4f * c - d) * t * t + (3f * b - a - 3f * c + d) * t * t * t)
                out += listOf(cr(stroke.x(p0), stroke.x(p1), stroke.x(p2), stroke.x(p3)), cr(stroke.y(p0), stroke.y(p1), stroke.y(p2), stroke.y(p3)), stroke.pressure(i))
            }
        }
        kept.last().let { out += listOf(stroke.x(it), stroke.y(it), stroke.pressure(it)) }
        return out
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
     * touched spot along the drag. Points within [PinchSettings.area] pixels along the line follow,
     * less the farther they are; [level] from 0 to 1 makes the pull narrower and sharper, scaled by
     * the drag's mean pressure when [PinchSettings.pressure]. [PinchSettings.ends] keeps both ends,
     * the far end, or neither in place. Without [PinchSettings.addPoints] only the line's own points
     * move; with it the line gains points every 2 px so the pull is a smooth curve.
     */
    fun pinch(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float, level: Float,
              settings: PinchSettings = PinchSettings()): VectorLayerContent {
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
        val own = PixelLine(stroke, frame)
        val line = if (settings.addPoints) VectorWidths.densified(own, 2f) else own
        if (line.count < 2) return content
        val touched = line.nearestIndex(px, py)
        val total = line.arc[line.count - 1].coerceAtLeast(1e-3f)
        val span = settings.area.coerceAtLeast(1f)
        val pressure = if (!settings.pressure) 1f else (0 until path.count).map(path::pressure).average().toFloat().takeIf { it > 0f } ?: 1f
        val sharpness = .5f + (level * pressure.coerceIn(0f, 1f)).coerceIn(0f, 1f) * 2.5f
        // With one end fixed, the end farther from the touch stays.
        val firstFar = line.arc[touched] > total / 2f
        fun toEnd(i: Int) = if (i <= touched) line.arc[i] / line.arc[touched].coerceAtLeast(1e-3f)
            else (total - line.arc[i]) / (total - line.arc[touched]).coerceAtLeast(1e-3f)
        fun weight(i: Int): Float {
            val along = abs(line.arc[i] - line.arc[touched]) / span
            if (along >= 1f) return 0f
            val s = 1f - along
            var w = Math.pow((s * s * (3f - 2f * s)).toDouble(), sharpness.toDouble()).toFloat()
            when (settings.ends) {
                app.inkloom.settings.PinchEnds.FIX_BOTH -> w *= toEnd(i).coerceIn(0f, 1f)
                app.inkloom.settings.PinchEnds.FIX_ONE -> if ((i <= touched) == firstFar) w *= toEnd(i).coerceIn(0f, 1f)
                app.inkloom.settings.PinchEnds.FREE -> Unit
            }
            return w
        }
        val moved = line.stroke.copy(points = (0 until line.count).flatMap { i ->
            val w = weight(i)
            listOf(frame.pageX(line.x[i] + dx * w), frame.pageY(line.y[i] + dy * w), line.stroke.pressure(i))
        }).let { if (line === own || stroke.diameter <= 0f) it else VectorWidths.withWidths(PixelLine(it, frame), line.width.copyOf()) }
        val pinched = content.copy(strokes = content.strokes.mapIndexed { index, it -> if (index == best) moved else it })
        if (!settings.connect) return pinched
        // Connect while pinching: an end the pull moved joins another line's end it now meets.
        val ends = PixelLine(moved, frame).let { listOf(it.x[0] to it.y[0], it.x[it.count - 1] to it.y[it.count - 1]) }
            .filterIndexed { k, _ -> (if (k == 0) weight(0) else weight(line.count - 1)) > 0f }
        return ends.fold(pinched) { current, (x, y) ->
            VectorLineJoin.connect(current, frame, VectorGesturePath(listOf(x, y, 1f)), reach, maxGap = reach, different = true)
        }
    }

    /** Pinch vector line's settings: see [pinch]. */
    data class PinchSettings(
        val area: Float = 30f,
        val ends: app.inkloom.settings.PinchEnds = app.inkloom.settings.PinchEnds.FIX_BOTH,
        val pressure: Boolean = true,
        val addPoints: Boolean = false,
        val connect: Boolean = false,
    )
}
