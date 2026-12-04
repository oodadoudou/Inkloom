package app.inkloom.document

import app.inkloom.settings.StrokeInput
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max

/**
 * CSP's Stabilization for a tool drawn with a pen, point by point as the pen moves: each point is
 * pulled toward the pen by a share that falls as [level] (0..100) rises. With [bySpeed] a fast
 * stroke is steadied more than a slow one. [pxPerUnit] turns the points' units into screen pixels.
 */
class StrokeSteadier(private val level: Int, private val bySpeed: Boolean, private val pxPerUnit: Float) {
    private var started = false
    private var steadyX = 0f
    private var steadyY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var travelled = 0f
    private var steps = 0

    /** The pen's mean travel per point so far, screen pixels: Post correction's "by speed". */
    val meanStepPx: Float get() = if (steps == 0) 0f else travelled / steps

    fun next(x: Float, y: Float): Pair<Float, Float> {
        if (!started) {
            started = true
            steadyX = x; steadyY = y; lastX = x; lastY = y
            return x to y
        }
        val stepPx = hypot(x - lastX, y - lastY) * pxPerUnit
        travelled += stepPx; steps++
        lastX = x; lastY = y
        if (level <= 0) { steadyX = x; steadyY = y; return x to y }
        val effective = if (bySpeed) level * (.5f + (stepPx / SPEED_PX).coerceAtMost(1.5f)) else level.toFloat()
        val follow = 1f / (1f + effective / 4f)
        steadyX += (x - steadyX) * follow
        steadyY += (y - steadyY) * follow
        return steadyX to steadyY
    }

    companion object {
        /** A pen step this long counts as an ordinary drawing speed. */
        const val SPEED_PX = 12f
    }
}

/** CSP's Post correction for a tool drawn with a pen, on the finished line. */
object StrokeCorrection {
    private const val REACH_PER_LEVEL_PX = .5f
    private const val CORNER_DEGREES = 70.0
    private const val MIN_CORNER_REACH_PX = 3f

    /**
     * [xy] (x, y pairs) smoothed as [input]'s Post correction asks; the line as it was when it is
     * off. Points are in units of [pxPerUnit] screen pixels; [viewScale] is the display scale, for
     * "by display scale" off; [meanStepPx] is the pen's speed (see [StrokeSteadier.meanStepPx]).
     * Both ends stay where they are, and with Sharpen corners so do the corners.
     */
    fun corrected(xy: FloatArray, input: StrokeInput, pxPerUnit: Float, viewScale: Float = 1f, meanStepPx: Float = 0f, closed: Boolean = false): FloatArray {
        val count = xy.size / 2
        if (!input.postCorrection || input.postCorrectionLevel <= 0 || count < 3 || pxPerUnit <= 0f) return xy
        var reachPx = input.postCorrectionLevel * REACH_PER_LEVEL_PX
        if (input.postCorrectionBySpeed && meanStepPx > 0f) reachPx *= (meanStepPx / StrokeSteadier.SPEED_PX).coerceIn(.5f, 2f)
        if (!input.postCorrectionByScale) reachPx *= viewScale.coerceIn(.1f, 10f)
        val px = FloatArray(xy.size) { xy[it] * pxPerUnit }
        val fixed = BooleanArray(count).also { it[0] = !closed; it[count - 1] = !closed }
        if (input.sharpenCorners) corners(px, max(reachPx / 2f, MIN_CORNER_REACH_PX)).forEach { fixed[it] = true }
        val out = if (input.postCorrectionBezier) bezier(px, fixed, reachPx) else smoothed(px, fixed, reachPx, closed)
        return FloatArray(out.size) { out[it] / pxPerUnit }
    }

    /**
     * Each free point moved to the weighted mean of its neighbours along the line that lie within
     * half [reach] of it (straight-line distance, so a shaking hand does not shrink the window), not
     * across a fixed point.
     */
    private fun smoothed(px: FloatArray, fixed: BooleanArray, reach: Float, closed: Boolean): FloatArray {
        val count = px.size / 2
        val out = px.copyOf()
        val half = reach / 2f
        if (half <= 0f) return out
        for (i in 0 until count) {
            if (fixed[i]) continue
            var sx = px[i * 2]; var sy = px[i * 2 + 1]; var weight = 1f
            for (direction in intArrayOf(-1, 1)) {
                var j = i
                while (true) {
                    val next = if (closed) (j + direction + count) % count else j + direction
                    if (next !in 0 until count || next == i) break
                    val distance = hypot(px[next * 2] - px[i * 2], px[next * 2 + 1] - px[i * 2 + 1])
                    if (distance > half) break
                    val w = 1f - distance / half
                    sx += px[next * 2] * w; sy += px[next * 2 + 1] * w; weight += w
                    j = next
                    if (fixed[next]) break
                }
            }
            out[i * 2] = sx / weight; out[i * 2 + 1] = sy / weight
        }
        return out
    }

    /** CSP's "Bezier curve": the line between fixed points reduced to a few anchors and drawn as a smooth curve through them. */
    private fun bezier(px: FloatArray, fixed: BooleanArray, reach: Float): FloatArray {
        val count = px.size / 2
        val result = ArrayList<Float>()
        var start = 0
        for (i in 1 until count) {
            if (!fixed[i] && i != count - 1) continue
            val piece = px.copyOfRange(start * 2, i * 2 + 2)
            val anchors = RulerGeometry.simplify(piece, .5f + reach * .15f)
            val curve = if (anchors.size >= 6) FigureGeometry.through(anchors, smooth = true, closed = false) else anchors
            val from = if (result.isEmpty()) 0 else 2
            for (k in from until curve.size) result += curve[k]
            start = i
        }
        return result.toFloatArray()
    }

    /** Indices where the line turns sharply, each the sharpest within [reach] along the line. */
    internal fun corners(px: FloatArray, reach: Float): List<Int> {
        val count = px.size / 2
        val turn = FloatArray(count)
        for (i in 1 until count - 1) {
            val a = neighbour(px, i, -1, reach) ?: continue
            val b = neighbour(px, i, 1, reach) ?: continue
            val ax = px[i * 2] - px[a * 2]; val ay = px[i * 2 + 1] - px[a * 2 + 1]
            val bx = px[b * 2] - px[i * 2]; val by = px[b * 2 + 1] - px[i * 2 + 1]
            val lengths = hypot(ax, ay) * hypot(bx, by)
            if (lengths <= 0f) continue
            turn[i] = Math.toDegrees(acos(((ax * bx + ay * by) / lengths).toDouble().coerceIn(-1.0, 1.0))).toFloat()
        }
        val arc = FloatArray(count)
        for (k in 1 until count) arc[k] = arc[k - 1] + hypot(px[k * 2] - px[k * 2 - 2], px[k * 2 + 1] - px[k * 2 - 1])
        return (1 until count - 1).filter { i ->
            if (turn[i] < CORNER_DEGREES) return@filter false
            var j = i - 1
            while (j > 0 && arc[i] - arc[j] <= reach) { if (turn[j] > turn[i]) return@filter false; j-- }
            j = i + 1
            while (j < count - 1 && arc[j] - arc[i] <= reach) { if (turn[j] >= turn[i]) return@filter false; j++ }
            true
        }
    }

    private fun neighbour(px: FloatArray, i: Int, direction: Int, reach: Float): Int? {
        var j = i; var along = 0f
        while (true) {
            val next = j + direction
            if (next !in 0 until px.size / 2) return j.takeIf { it != i }
            along += hypot(px[next * 2] - px[j * 2], px[next * 2 + 1] - px[j * 2 + 1])
            j = next
            if (along >= reach) return j
        }
    }
}
