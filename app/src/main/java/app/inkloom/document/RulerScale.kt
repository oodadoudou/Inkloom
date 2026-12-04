package app.inkloom.document

import kotlinx.serialization.Serializable

/** CSP's ruler Scale: a length unit, Equal division or Golden ratio. */
@Serializable
enum class RulerScaleUnit { PX, CM, MM, IN, PT, Q, EQUAL, GOLDEN }

/** A scale mark [at] page pixels along a ruler; [major] marks are drawn longer. */
data class RulerTick(val at: Float, val major: Boolean)

/** CSP's scale shown on a ruler: its [unit] and, for Equal division, the number of [divisions]. */
@Serializable
data class RulerScale(val unit: RulerScaleUnit = RulerScaleUnit.MM, val divisions: Int = 4) {
    fun normalized(): RulerScale = copy(divisions = divisions.coerceIn(MIN_DIVISIONS, MAX_DIVISIONS))

    /** The marks along a ruler [length] page pixels long on a page of [dpi], from its start. */
    fun ticks(length: Float, dpi: Float): List<RulerTick> {
        if (!(length > 0f) || !length.isFinite()) return emptyList()
        return when (unit) {
            RulerScaleUnit.EQUAL -> normalized().divisions.let { n -> (0..n).map { RulerTick(length * it / n, it == 0 || it == n) } }
            RulerScaleUnit.GOLDEN -> listOf(0f, 1f - GOLDEN, GOLDEN, 1f).mapIndexed { i, t -> RulerTick(length * t, i == 0 || i == 3) }
            else -> {
                val (minor, every) = step(dpi.coerceAtLeast(1f))
                var stride = 1
                while (length / (minor * stride) > MAX_TICKS) stride *= 10
                (0..(length / (minor * stride)).toInt()).map { k -> RulerTick(k * minor * stride, (k * stride) % every == 0) }
            }
        }
    }

    /** The smallest mark in page pixels, and how many of them make a long mark. */
    private fun step(dpi: Float): Pair<Float, Int> = when (unit) {
        RulerScaleUnit.PX -> 10f to 10
        RulerScaleUnit.CM, RulerScaleUnit.MM -> dpi / 25.4f to 10
        RulerScaleUnit.IN -> dpi / 16f to 16
        RulerScaleUnit.PT -> dpi / 72f * 10f to 10
        RulerScaleUnit.Q -> dpi / 25.4f to 10
        else -> 10f to 10
    }

    companion object {
        const val MIN_DIVISIONS = 2
        const val MAX_DIVISIONS = 100
        const val MAX_TICKS = 2000
        const val GOLDEN = .618034f
    }
}

/** CSP's quadratic and cubic Bezier rulers: anchors with one or two control points between them. */
object RulerCurves {
    private const val SAMPLES = 24

    /** [p] (pixel x, y pairs) as the curve [kind] draws it; other kinds pass through. */
    fun sampled(kind: RulerPathKind, p: FloatArray): FloatArray {
        val per = when (kind) { RulerPathKind.QUADRATIC -> 2; RulerPathKind.CUBIC -> 3; else -> return p }
        val n = p.size / 2
        if (n <= per) return p
        val out = ArrayList<Float>(n * SAMPLES)
        out += p[0]; out += p[1]
        var i = 0
        while (i + per < n) {
            for (s in 1..SAMPLES) {
                val t = s / SAMPLES.toFloat()
                val (x, y) = if (per == 2) quadratic(p, i, t) else cubic(p, i, t)
                out += x; out += y
            }
            i += per
        }
        // Points left over after the last whole segment join with straight lines.
        for (k in i + 1 until n) { out += p[k * 2]; out += p[k * 2 + 1] }
        return out.toFloatArray()
    }

    private fun quadratic(p: FloatArray, i: Int, t: Float): Pair<Float, Float> {
        val u = 1f - t
        fun at(axis: Int) = u * u * p[i * 2 + axis] + 2f * u * t * p[(i + 1) * 2 + axis] + t * t * p[(i + 2) * 2 + axis]
        return at(0) to at(1)
    }

    private fun cubic(p: FloatArray, i: Int, t: Float): Pair<Float, Float> {
        val u = 1f - t
        fun at(axis: Int) = u * u * u * p[i * 2 + axis] + 3f * u * u * t * p[(i + 1) * 2 + axis] +
            3f * u * t * t * p[(i + 2) * 2 + axis] + t * t * t * p[(i + 3) * 2 + axis]
        return at(0) to at(1)
    }
}
