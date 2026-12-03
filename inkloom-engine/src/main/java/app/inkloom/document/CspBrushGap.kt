package app.inkloom.document

/** CSP Stroke > Gap modes. The integer order follows the SUT Variant schema. */
object CspBrushGap {
    const val FIXED = 0
    const val WIDE = 1
    const val NORMAL = 2
    const val NARROW = 3

    /**
     * Normal's spacing (fraction of the size) against hardness (0–1), measured in CSP 1.5 with a
     * round tip: softer tips are spaced wider. Wide is 1.5 × and Narrow 0.5 × Normal.
     */
    private val HARDNESS = floatArrayOf(.01f, .30f, .60f, .95f, 1f)
    private val NORMAL_SPACING = floatArrayOf(.24f, .22f, .16f, .09f, .08f)
    private val TANGENTS = monotoneTangents(HARDNESS, NORMAL_SPACING)

    fun normalize(mode: Int): Int = mode.coerceIn(FIXED, NARROW)

    /** The spacing CSP uses for [mode]; a fixed gap keeps [fixedRatio]. */
    fun ratio(mode: Int, fixedRatio: Float, hardness: Float = 1f): Float = when (normalize(mode)) {
        WIDE -> normalSpacing(hardness) * 1.5f
        NORMAL -> normalSpacing(hardness)
        NARROW -> normalSpacing(hardness) * .5f
        else -> fixedRatio.coerceIn(.01f, 2f)
    }

    /** Normal's spacing at [hardness], a monotone cubic through the measured points. */
    fun normalSpacing(hardness: Float): Float {
        val h = hardness.coerceIn(HARDNESS.first(), HARDNESS.last())
        var i = 0
        while (i < HARDNESS.size - 2 && h > HARDNESS[i + 1]) i++
        val span = HARDNESS[i + 1] - HARDNESS[i]
        val t = (h - HARDNESS[i]) / span
        val t2 = t * t; val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * NORMAL_SPACING[i] + (t3 - 2 * t2 + t) * span * TANGENTS[i] +
            (-2 * t3 + 3 * t2) * NORMAL_SPACING[i + 1] + (t3 - t2) * span * TANGENTS[i + 1]
    }

    /** Fritsch–Carlson tangents: the curve never overshoots between points. */
    private fun monotoneTangents(x: FloatArray, y: FloatArray): FloatArray {
        val n = x.size
        val slopes = FloatArray(n - 1) { (y[it + 1] - y[it]) / (x[it + 1] - x[it]) }
        val m = FloatArray(n) { i ->
            when (i) {
                0 -> slopes[0]
                n - 1 -> slopes[n - 2]
                else -> if (slopes[i - 1] * slopes[i] <= 0f) 0f else (slopes[i - 1] + slopes[i]) / 2f
            }
        }
        for (i in 0 until n - 1) {
            if (slopes[i] == 0f) { m[i] = 0f; m[i + 1] = 0f; continue }
            val a = m[i] / slopes[i]; val b = m[i + 1] / slopes[i]
            val s = a * a + b * b
            if (s > 9f) { val k = 3f / kotlin.math.sqrt(s); m[i] = k * a * slopes[i]; m[i + 1] = k * b * slopes[i] }
        }
        return m
    }

    fun displayName(mode: Int): String = when (normalize(mode)) {
        WIDE -> "Wide"
        NORMAL -> "Normal"
        NARROW -> "Narrow"
        else -> "Fixed"
    }
}
