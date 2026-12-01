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

    /** [widthScale] widens or narrows the correction (Adjust by speed and by scale). */
    fun apply(samples: List<StrokeSample>, amount: Float, keepSharpAngles: Boolean, widthScale: Float = 1f): List<StrokeSample> {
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
