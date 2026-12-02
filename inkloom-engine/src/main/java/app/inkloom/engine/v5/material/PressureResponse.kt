package app.inkloom.engine.v5.material

/** Immutable piecewise-linear pressure response. Empty points mean a linear response. */
class PressureResponse(
    val enabled: Boolean,
    minimum: Float,
    points: List<Pair<Float, Float>> = emptyList(),
) {
    val minimum = minimum.coerceIn(0f, 1f)
    private val curve = points
        .filter { (x, y) -> x.isFinite() && y.isFinite() }
        .map { (x, y) -> x.coerceIn(0f, 1f) to y.coerceIn(0f, 1f) }
        .sortedBy(Pair<Float, Float>::first)
        .distinctBy(Pair<Float, Float>::first)
        .let { normalized ->
            buildList {
                if (normalized.firstOrNull()?.first != 0f) add(0f to 0f)
                addAll(normalized)
                if (normalized.lastOrNull()?.first != 1f) add(1f to 1f)
            }
        }

    /**
     * Tangents for a monotone cubic through the points (Fritsch–Carlson): CSP draws its pressure
     * graphs as smooth curves through their control points, never overshooting them.
     */
    private val tangents: FloatArray = run {
        val n = curve.size
        val slopes = FloatArray(maxOf(0, n - 1)) { i ->
            val dx = curve[i + 1].first - curve[i].first
            if (dx <= 1e-6f) 0f else (curve[i + 1].second - curve[i].second) / dx
        }
        val m = FloatArray(n) { i ->
            when {
                n < 2 -> 0f
                i == 0 -> slopes[0]
                i == n - 1 -> slopes[n - 2]
                slopes[i - 1] * slopes[i] <= 0f -> 0f
                else -> (slopes[i - 1] + slopes[i]) / 2f
            }
        }
        for (i in slopes.indices) {
            if (slopes[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / slopes[i]; val b = m[i + 1] / slopes[i]
            val h = a * a + b * b
            if (h > 9f) { val t = 3f / kotlin.math.sqrt(h); m[i] = t * a * slopes[i]; m[i + 1] = t * b * slopes[i] }
        }
        m
    }

    fun evaluate(rawPressure: Float): Float {
        if (!enabled) return 1f
        val pressure = rawPressure.coerceIn(0f, 1f)
        val upper = curve.indexOfFirst { it.first >= pressure }.takeIf { it >= 0 } ?: curve.lastIndex
        if (upper <= 0) return mapMinimum(curve.first().second)
        val left = curve[upper - 1]
        val right = curve[upper]
        val span = right.first - left.first
        if (span <= 1e-6f) return mapMinimum(right.second)
        val t = (pressure - left.first) / span
        val t2 = t * t; val t3 = t2 * t
        val value = (2 * t3 - 3 * t2 + 1) * left.second + (t3 - 2 * t2 + t) * span * tangents[upper - 1] +
            (-2 * t3 + 3 * t2) * right.second + (t3 - t2) * span * tangents[upper]
        return mapMinimum(value)
    }

    private fun mapMinimum(value: Float): Float = minimum + (1f - minimum) * value.coerceIn(0f, 1f)

    companion object {
        val CONSTANT = PressureResponse(enabled = false, minimum = 1f)
    }
}

