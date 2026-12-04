package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.coordinates.DocumentPoint
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min

/**
 * Pen-up refit of a finished stroke: each point moves to an arc-length Gaussian average of its
 * neighbours. Ends stay put, the window narrows toward them so the line does not shrink, and with
 * sharp angles kept, corners stay fixed and split the smoothing.
 */
object StrokePostCorrection {
    /** Smoothing radius (one sigma) at full strength, in document pixels. */
    const val MAXIMUM_SIGMA_PIXELS = 14f
    private const val SHARP_ANGLE_RADIANS = 1.15f

    /**
     * [widthScale] widens or narrows the correction (Adjust by speed and by scale). With [bezier]
     * (CSP's Bezier curve) the corrected line is then refitted as a chain of cubic curves through
     * fewer key points, the stronger the correction the fewer, keeping every sample's own values.
     */
    fun apply(samples: List<StrokeSample>, amount: Float, keepSharpAngles: Boolean, widthScale: Float = 1f, bezier: Boolean = false): List<StrokeSample> {
        if (samples.size < 3 || amount <= 0f) return samples
        val count = samples.size
        val arc = FloatArray(count)
        for (index in 1 until count) {
            val a = samples[index - 1].point
            val b = samples[index].point
            arc[index] = arc[index - 1] + hypot(b.x - a.x, b.y - a.y)
        }
        val sigma = MAXIMUM_SIGMA_PIXELS * amount.coerceIn(0f, 1f) * widthScale.takeIf { it.isFinite() && it > 0f }.let { it ?: 1f }
        if (sigma < .25f || arc[count - 1] <= 0f) return samples
        val fixed = BooleanArray(count)
        fixed[0] = true
        fixed[count - 1] = true
        if (keepSharpAngles) markCorners(samples, arc, sigma, fixed)
        val nextFixed = IntArray(count)
        nextFixed[count - 1] = count - 1
        for (index in count - 2 downTo 0) nextFixed[index] = if (fixed[index]) index else nextFixed[index + 1]
        val result = ArrayList<StrokeSample>(count)
        var low = 0
        for (index in 0 until count) {
            if (fixed[index]) {
                low = index
                result += samples[index]
                continue
            }
            val high = nextFixed[index]
            val halfWindow = min(3f * sigma, min(arc[index] - arc[low], arc[high] - arc[index]))
            if (halfWindow <= 1e-3f) {
                result += samples[index]
                continue
            }
            val localSigma = halfWindow / 3f
            val inverse = 1f / (2f * localSigma * localSigma)
            var weightSum = 0f
            var x = 0f
            var y = 0f
            var first = index
            while (first > low && arc[index] - arc[first - 1] <= halfWindow) first--
            var neighbour = first
            while (neighbour <= high && arc[neighbour] - arc[index] <= halfWindow) {
                val offset = arc[neighbour] - arc[index]
                val weight = exp(-offset * offset * inverse)
                weightSum += weight
                x += samples[neighbour].point.x * weight
                y += samples[neighbour].point.y * weight
                neighbour++
            }
            result += samples[index].copy(point = DocumentPoint(x / weightSum, y / weightSum))
        }
        return if (bezier) refit(result, fixed, sigma) else result
    }

    /**
     * Key points by Ramer–Douglas–Peucker at [sigma] / 2 (corners and ends always kept), joined by
     * Catmull–Rom cubics (tangents zero-length at corners and ends, so corners stay sharp). Each
     * sample moves onto the curve at its share of arc length between its two keys.
     */
    internal fun refit(samples: List<StrokeSample>, fixed: BooleanArray, sigma: Float): List<StrokeSample> {
        val count = samples.size
        if (count < 3) return samples
        val keep = fixed.copyOf()
        val tolerance = (sigma * .5f).coerceAtLeast(.5f)
        fun rdp(first: Int, last: Int) {
            if (last - first < 2) return
            val a = samples[first].point; val b = samples[last].point
            val dx = b.x - a.x; val dy = b.y - a.y
            val length = hypot(dx, dy)
            var worst = -1; var distance = tolerance
            for (i in first + 1 until last) {
                val p = samples[i].point
                val d = if (length < 1e-6f) hypot(p.x - a.x, p.y - a.y) else kotlin.math.abs((p.x - a.x) * dy - (p.y - a.y) * dx) / length
                if (d > distance) { distance = d; worst = i }
            }
            if (worst >= 0) { keep[worst] = true; rdp(first, worst); rdp(worst, last) }
        }
        var from = 0
        for (i in 1 until count) if (fixed[i]) { rdp(from, i); from = i }
        val keys = (0 until count).filter { keep[it] }
        if (keys.size < 2) return samples
        val arc = FloatArray(count)
        for (i in 1 until count) arc[i] = arc[i - 1] + hypot(samples[i].point.x - samples[i - 1].point.x, samples[i].point.y - samples[i - 1].point.y)
        // Catmull–Rom direction at key k (unit), none where the line has a corner or ends.
        fun direction(k: Int): Pair<Float, Float> {
            val index = keys[k]
            if (k == 0 || k == keys.lastIndex || fixed[index]) return 0f to 0f
            val prev = samples[keys[k - 1]].point; val next = samples[keys[k + 1]].point
            val length = hypot(next.x - prev.x, next.y - prev.y)
            return if (length < 1e-6f) 0f to 0f else (next.x - prev.x) / length to (next.y - prev.y) / length
        }
        val result = ArrayList<StrokeSample>(count)
        for (k in 0 until keys.lastIndex) {
            val i0 = keys[k]; val i1 = keys[k + 1]
            val p0 = samples[i0].point; val p1 = samples[i1].point
            // Tangents scaled to this span's chord so uneven key spacing never loops.
            val chord = hypot(p1.x - p0.x, p1.y - p0.y)
            val (d0x, d0y) = direction(k); val (d1x, d1y) = direction(k + 1)
            val m0x = d0x * chord; val m0y = d0y * chord; val m1x = d1x * chord; val m1y = d1y * chord
            val span = (arc[i1] - arc[i0]).coerceAtLeast(1e-6f)
            for (i in i0 until i1) {
                val t = (arc[i] - arc[i0]) / span
                val t2 = t * t; val t3 = t2 * t
                val h00 = 2 * t3 - 3 * t2 + 1; val h10 = t3 - 2 * t2 + t; val h01 = -2 * t3 + 3 * t2; val h11 = t3 - t2
                result += samples[i].copy(point = DocumentPoint(
                    h00 * p0.x + h10 * m0x + h01 * p1.x + h11 * m1x,
                    h00 * p0.y + h10 * m0y + h01 * p1.y + h11 * m1y))
            }
        }
        result += samples[count - 1]
        return result
    }

    /** A corner turns more than [SHARP_ANGLE_RADIANS] between the path one sigma before and after it. */
    private fun markCorners(samples: List<StrokeSample>, arc: FloatArray, sigma: Float, fixed: BooleanArray) {
        var before = 0
        var after = 0
        for (index in 1 until samples.lastIndex) {
            while (before < index && arc[index] - arc[before + 1] >= sigma) before++
            if (after < index) after = index
            while (after < samples.lastIndex && arc[after] - arc[index] < sigma) after++
            val p = samples[index].point
            val a = samples[before].point
            val b = samples[after].point
            val inX = p.x - a.x
            val inY = p.y - a.y
            val outX = b.x - p.x
            val outY = b.y - p.y
            val lengths = hypot(inX, inY) * hypot(outX, outY)
            if (lengths <= 1e-6f) continue
            val turn = acos(((inX * outX + inY * outY) / lengths).coerceIn(-1f, 1f))
            if (turn > SHARP_ANGLE_RADIANS) fixed[index] = true
        }
    }
}
