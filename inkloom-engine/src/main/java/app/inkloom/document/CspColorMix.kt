package app.inkloom.document

/** CSP Ink > Color mixing. Inkloom persists this explicitly; legacy SUT files do not. */
object CspColorMixMode {
    const val BLEND = 0
    const val RUNNING_COLOR = 1
    const val SMEAR = 2

    fun normalize(value: Int): Int = value.coerceIn(BLEND, SMEAR)

    /**
     * The .sut keeps no mode code. Read from the user's 45 mixing brushes by their names:
     * `BrushWaterColor` set is Running color (watercolour markers, wet gouache, water drops);
     * Amount and Density of paint both 0 is Smear (CSP's Japanese "引きずり", a pure smudge);
     * anything else is Blend. Intensity of blur is no sign: it is 5 on nearly every brush.
     */
    fun inferFromSut(enabled: Boolean, amountOfPaint: Float, densityOfPaint: Float, runningColor: Boolean): Int? = when {
        !enabled -> null
        runningColor -> RUNNING_COLOR
        amountOfPaint <= .001f && densityOfPaint <= .001f -> SMEAR
        else -> BLEND
    }
}

object CspPigmentMixingMode {
    const val STANDARD = 0
    const val PERCEPTUAL = 1

    fun normalize(value: Int): Int = if (value == PERCEPTUAL) PERCEPTUAL else STANDARD
}

object CspBrightnessCorrection {
    /** SUT stores 0 when unavailable and five perceptual levels as 1..5 (3 is neutral). */
    const val NEUTRAL = 3

    fun normalize(value: Int): Int = value.takeIf { it in 1..5 } ?: NEUTRAL
}

/** A straight (not premultiplied) colour, channels 0..1. */
data class MixColor(val r: Float, val g: Float, val b: Float, val a: Float) {
    companion object {
        val CLEAR = MixColor(0f, 0f, 0f, 0f)
        fun fromArgb(argb: Int) = MixColor(((argb ushr 16) and 255) / 255f, ((argb ushr 8) and 255) / 255f, (argb and 255) / 255f,
            (argb ushr 24) / 255f)
    }
}

/**
 * CSP's Ink > Color mixing as Inkloom runs it. CSP's manual gives what each setting does but no
 * formula, so every formula is one named function here, to be tuned against CSP's own strokes.
 *
 * Per dab, against the layer as it was before the stroke: Blend and Smear carry the colours the
 * brush has passed over, taking some of the colour under it each dab ([carriedPickup]); Running
 * color takes only the colour under the brush now. Amount of paint is the drawing colour's share of the RGB ([mixRgb]), Density of paint its
 * share of the alpha ([mixAlpha]); Color stretch keeps the drawing colour as-is near the stroke
 * start ([stretchCanvasWeight]).
 */
object CspColorMixing {
    /** Share of the colour under the brush the carried paint takes per dab, at a gap of a tenth of the brush. */
    const val CARRY_PER_TENTH = .25f
    /** At Color stretch 100% the drawing colour stays as-is this many brush widths from the start. */
    const val STRETCH_BRUSH_WIDTHS = 10f

    /** Blend and Smear: how much of the colour under the brush the carried paint takes at a dab [spacingRatio] apart. */
    fun carriedPickup(spacingRatio: Float): Float =
        1f - (1f - CARRY_PER_TENTH).pow((spacingRatio / .1f).coerceIn(.05f, 10f))

    /** Blend and Smear: the carried paint after taking [pickup] of the colour [under] the brush, weighted by alpha. */
    fun carry(carried: MixColor, under: MixColor, pickup: Float): MixColor {
        val t = pickup.coerceIn(0f, 1f)
        val a = carried.a + (under.a - carried.a) * t
        if (a <= 1e-6f) return MixColor.CLEAR
        fun channel(c: Float, u: Float) = (c * carried.a + (u * under.a - c * carried.a) * t) / a
        return MixColor(channel(carried.r, under.r), channel(carried.g, under.g), channel(carried.b, under.b), a)
    }

    /** Pen pressure on Amount or Density of paint: [minimum] at no pressure, full at full. */
    fun pressureScale(minimum: Float?, pressure: Float): Float =
        if (minimum == null) 1f else minimum + (1f - minimum) * pressure.coerceIn(0f, 1f)

    /** Color stretch: the canvas colour's weight [distance] pixels from the stroke start, 0 (drawing colour as-is) to 1. */
    fun stretchCanvasWeight(distance: Float, diameter: Float, stretch: Float): Float {
        if (stretch <= 0f) return 1f
        return (distance / (stretch * STRETCH_BRUSH_WIDTHS * diameter.coerceAtLeast(1f))).coerceIn(0f, 1f)
    }

    /**
     * Amount of paint: the drawing colour's share of the RGB against [canvas], weighted by how much
     * colour the canvas holds (a clear canvas gives no colour of its own).
     */
    fun mixRgb(canvas: MixColor, paint: MixColor, amount: Float, perceptual: Boolean, brightness: Int): MixColor {
        val canvasWeight = (1f - amount.coerceIn(0f, 1f)) * canvas.a
        val paintWeight = amount.coerceIn(0f, 1f) * paint.a
        val total = canvasWeight + paintWeight
        if (total <= 1e-6f) return canvas.copy(a = 0f)
        val t = paintWeight / total
        return if (perceptual) perceptualMix(canvas, paint, t, brightness) else standardMix(canvas, paint, t)
    }

    /** Density of paint: the drawing colour's share of the alpha (a fully opaque drawing colour). */
    fun mixAlpha(canvasAlpha: Float, density: Float): Float = canvasAlpha + (1f - canvasAlpha) * density.coerceIn(0f, 1f)

    /** Smear has no Density of paint: the paint's alpha comes with its colour, by Amount of paint. */
    fun smearAlpha(canvasAlpha: Float, amount: Float): Float = mixAlpha(canvasAlpha, amount)

    /** Running color's Intensity of blur: how far from the centre the colour under the brush is read. */
    fun runningPickupOffset(radius: Float, automatic: Boolean, blurPixels: Float): Float =
        if (automatic) radius * .5f else blurPixels.coerceIn(0f, radius * 4f)

    /** Standard mixing (CSP Ver. 1): straight sRGB interpolation. */
    fun standardMix(from: MixColor, to: MixColor, t: Float): MixColor =
        MixColor(from.r + (to.r - from.r) * t, from.g + (to.g - from.g) * t, from.b + (to.b - from.b) * t, 1f)

    /**
     * Perceptual mixing: interpolation in an LMS cone space with a power response (OKLab's at
     * Brightness correction 3), which keeps the in-between colours brighter and less dull.
     */
    fun perceptualMix(from: MixColor, to: MixColor, t: Float, brightness: Int): MixColor {
        val power = brightnessPower(brightness)
        val a = toLms(from).map { it.coerceAtLeast(0f).pow(power) }
        val b = toLms(to).map { it.coerceAtLeast(0f).pow(power) }
        val mixed = FloatArray(3) { i -> (a[i] + (b[i] - a[i]) * t).coerceAtLeast(0f).pow(1f / power) }
        return fromLms(mixed)
    }

    /**
     * Brightness correction's five levels as the power of the cone response. CSP's manual doesn't say
     * what the levels do, so every level mixes as the neutral one (OKLab's cube root) until they are
     * matched against CSP's own strokes; the .sut level is kept on the brush.
     */
    @Suppress("UNUSED_PARAMETER")
    fun brightnessPower(level: Int): Float = 1f / 3f

    private fun linear(c: Float): Float = if (c <= .04045f) c / 12.92f else ((c + .055f) / 1.055f).pow(2.4f)
    private fun gamma(c: Float): Float = (if (c <= .0031308f) c * 12.92f else 1.055f * c.coerceAtLeast(0f).pow(1f / 2.4f) - .055f).coerceIn(0f, 1f)

    private fun toLms(c: MixColor): List<Float> {
        val r = linear(c.r); val g = linear(c.g); val b = linear(c.b)
        return listOf(.4122214708f * r + .5363325363f * g + .0514459929f * b,
            .2119034982f * r + .6806995451f * g + .1073969566f * b,
            .0883024619f * r + .2817188376f * g + .6299787005f * b)
    }

    private fun fromLms(lms: FloatArray): MixColor {
        val (l, m, s) = Triple(lms[0], lms[1], lms[2])
        return MixColor(gamma(4.0767416621f * l - 3.3077115913f * m + .2309699292f * s),
            gamma(-1.2684380046f * l + 2.6097574011f * m - .3413193965f * s),
            gamma(-.0041960863f * l - .7034186147f * m + 1.7076147010f * s), 1f)
    }

    private fun Float.pow(exponent: Float): Float = Math.pow(toDouble(), exponent.toDouble()).toFloat()
}
