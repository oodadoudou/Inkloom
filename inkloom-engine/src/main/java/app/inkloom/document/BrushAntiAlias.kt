package app.inkloom.document

/**
 * The four AntiAlias modes. Measured on sample strokes (hard round tip, size 40): the ramp lies inside
 * the nominal edge, so the stroke keeps its width; the edge pixels, outermost first, carry
 * Weak .51; Middle .33, .93; Strong .25, .81, .99 of full ink.
 */
object BrushAntiAlias {
    const val NONE = 0
    const val WEAK = 1
    const val MEDIUM = 2
    const val STRONG = 3

    /** Inside distance (px, at a pixel centre) against ink, through the measured edge pixels. */
    private val WEAK_PROFILE = floatArrayOf(0f, 0f, .5f, .51f, 1f, 1f)
    private val MEDIUM_PROFILE = floatArrayOf(0f, 0f, .5f, .33f, 1.5f, .93f, 2f, 1f)
    private val STRONG_PROFILE = floatArrayOf(0f, 0f, .5f, .25f, 1.5f, .81f, 2.5f, .99f, 3f, 1f)

    fun normalize(mode: Int): Int = mode.coerceIn(NONE, STRONG)

    fun enabled(mode: Int): Boolean = normalize(mode) != NONE

    /** How far inside the edge the ramp reaches, in pixels. */
    fun rampWidth(mode: Int): Float = profile(mode)?.let { it[it.size - 2] } ?: 0f

    /** Ink at a pixel whose centre lies [inside] pixels inside a hard edge (negative outside). */
    fun edgeCoverage(inside: Float, mode: Int): Float {
        if (!inside.isFinite() || inside <= 0f) return 0f
        val points = profile(mode) ?: return 1f
        if (inside >= points[points.size - 2]) return points.last()
        var i = 0
        while (inside > points[i + 2]) i += 2
        val t = (inside - points[i]) / (points[i + 2] - points[i])
        return points[i + 1] + (points[i + 3] - points[i + 1]) * t
    }

    private fun profile(mode: Int): FloatArray? = when (normalize(mode)) {
        WEAK -> WEAK_PROFILE
        MEDIUM -> MEDIUM_PROFILE
        STRONG -> STRONG_PROFILE
        else -> null
    }

    /**
     * A tip image's own edge coverage under the mode. The image carries no distance from its edge,
     * so a half-covered pixel takes the measured outermost value (Weak ½, Strong ¼); Middle keeps
     * the image's coverage, which the native fast path draws.
     */
    fun shapeCoverage(value: Float, mode: Int): Float {
        val coverage = value.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
        return when (normalize(mode)) {
            NONE -> if (coverage >= .5f) 1f else 0f
            WEAK -> (coverage * 2f - .5f).coerceIn(0f, 1f)
            STRONG -> coverage * coverage
            else -> coverage
        }
    }

    /** How much of a pixel a tip image is averaged over under [mode]: None looks at the pixel's centre only. */
    fun tipFootprint(mode: Int): Float = when (normalize(mode)) {
        NONE -> 0f
        WEAK -> .5f
        else -> 1f
    }

    /**
     * [shapeCoverage] for a tip image sampled at its mode's own footprint (BrushTipMask.levelForOutput),
     * which already makes the edge sharper or softer. The image's greys are paint the brush lays
     * thinly, not edges, so only None cuts them.
     */
    fun tipCoverage(value: Float, mode: Int): Float = if (keepsTipGreys(mode)) value else shapeCoverage(value, mode)

    fun keepsTipGreys(mode: Int): Boolean = normalize(mode) != NONE

    /** Middle and Strong read a tip image over whole pixels, as the native depositors do, Strong from a softer copy of it. */
    fun readsTipByWholePixels(mode: Int): Boolean = normalize(mode) >= MEDIUM
}
