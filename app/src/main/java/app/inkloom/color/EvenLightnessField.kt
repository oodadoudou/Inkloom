package app.inkloom.color

/**
 * The colour field of the even-lightness wheel: lightness from white at the top to black at the
 * bottom, chroma from grey at the left to the most any lightness of the hue reaches at the right.
 * A point the screen has no colour for is clear.
 */
internal object EvenLightnessField {
    /** How far the hue ring is turned, degrees, so that red stands where it stands on the other wheels. */
    const val RING_TURN = 210f - 29.23f
    private const val RING_LIGHTNESS = .72f
    private const val RING_CHROMA = .13f
    private const val REACH_STEPS = 48

    /** The most chroma any lightness of [hue] reaches: the field's right edge. */
    fun reach(hue: Float): Float {
        var most = .01f
        for (i in 1 until REACH_STEPS) most = maxOf(most, ColorSpaces.maxChroma(i / REACH_STEPS.toFloat(), hue))
        return most
    }

    /** The ring's colour at [hue]: one lightness all the way round. */
    fun ring(hue: Float): Int = ColorSpaces.fromOkLch(OkLch(RING_LIGHTNESS, RING_CHROMA, hue))

    /** The field for [hue] as [size] x [size] straight colours, each passed through [shown]. */
    fun pixels(hue: Float, size: Int, shown: (Int) -> Int = { it }): IntArray {
        val step = reach(hue) / (size - 1f)
        val out = IntArray(size * size)
        for (y in 0 until size) {
            val lightness = 1f - y / (size - 1f)
            val most = ColorSpaces.maxChroma(lightness, hue)
            for (x in 0 until size) {
                // One pixel past the edge is still painted, so that the edge blends without a gap.
                if (step * x > most + step) break
                out[y * size + x] = shown(ColorSpaces.fromOkLch(OkLch(lightness, minOf(step * x, most), hue)))
            }
        }
        return out
    }
}
