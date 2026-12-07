package app.inkloom.document

/** Ink > Color mixing. Inkloom persists this explicitly; legacy SUT files do not. */
object ColorMixMode {
    const val BLEND = 0
    const val RUNNING_COLOR = 1
    const val SMEAR = 2
    /** Paint blend: blending, water and colour persistence, as one painter's brush ([PaintBlending]). */
    const val PAINT_BLEND = 3

    fun normalize(value: Int): Int = value.coerceIn(BLEND, PAINT_BLEND)

    /**
     * The .sut keeps no mode code. Read from the user's 45 mixing brushes by their names:
     * `BrushWaterColor` set is Running color (watercolour markers, wet gouache, water drops);
     * Amount and Density of paint both 0 is Smear (Japanese "引きずり", a pure smudge);
     * anything else is Blend. Intensity of blur is no sign: it is 5 on nearly every brush.
     */
    fun inferFromSut(enabled: Boolean, amountOfPaint: Float, densityOfPaint: Float, runningColor: Boolean): Int? = when {
        !enabled -> null
        runningColor -> RUNNING_COLOR
        amountOfPaint <= .001f && densityOfPaint <= .001f -> SMEAR
        else -> BLEND
    }
}

object PigmentMixingMode {
    const val STANDARD = 0
    const val PERCEPTUAL = 1

    fun normalize(value: Int): Int = if (value == PERCEPTUAL) PERCEPTUAL else STANDARD
}

object BrightnessCorrection {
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
 * Ink > Color mixing as Inkloom runs it. The manual gives what each setting does but no
 * formula, so every formula is one named function here, to be tuned against sample strokes.
 *
 * Per dab, against the layer as it was before the stroke: Blend and Smear carry the colours the
 * brush has passed over, taking some of the colour under it each dab ([carriedPickup]); Running
 * color takes only the colour under the brush now. Amount of paint is the drawing colour's share of the RGB ([mixRgb]), Density of paint its
 * share of the alpha ([mixAlpha]); Color stretch keeps the drawing colour as-is near the stroke
 * start ([stretchCanvasWeight]).
 */
object ColorMixing {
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

    /** Standard mixing (Ver. 1): straight sRGB interpolation. */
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
     * Brightness correction's five levels as the power of the cone response. The manual doesn't say
     * what the levels do, so every level mixes as the neutral one (OKLab's cube root) until they are
     * matched against sample strokes; the .sut level is kept on the brush.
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

/**
 * Paint blend, the brush model of the fluid painting feel. Four values decide each dab's paint:
 * Blending (how much of the colour under the brush replaces the drawing colour), Water (how
 * transparent the paint is: a stroke settles at that opacity however often it passes), Persistence
 * (how long the brush keeps the colour it picked up) and Keep opacity (blending changes the colour
 * but never thins the paint). The colour comes from the layer as it was before the stroke and
 * fades slowly from the brush even at Persistence 0, so it trails out behind; the opacity also
 * counts the stroke's own fresh paint, so a stroke stays solid where it passes over nothing.
 * Every formula is one function here, matched against sample strokes.
 */
/** How a paint-blend brush joins the colour it carries to its drawing colour (WetMixSettings.paintMode). */
object PaintMixMode {
    const val NORMAL = 0
    /** Takes up the carried colour readily and keeps the mix bright. */
    const val VIVID = 1
    /** Takes up the carried colour readily and darkens toward it. */
    const val DEEP = 2
    /** Shades the paint by the carried colour, as pigments layered over each other. */
    const val MULTIPLY = 3

    fun normalize(value: Int): Int = value.coerceIn(NORMAL, MULTIPLY)
}

object PaintBlending {
    /** Share of its carried colour the brush keeps per dab a tenth of the brush apart, at Persistence 0 and 100%. */
    const val KEEP_PER_TENTH_AT_NONE = .94f
    const val KEEP_PER_TENTH_AT_FULL = .98f
    /** Water's opacity curve: the paint's opacity is (1 - water) to this power. */
    const val WATER_OPACITY_POWER = .6f

    /** Share of the carried colour kept per dab [spacingRatio] apart. */
    fun keptPerDab(persistence: Float, spacingRatio: Float): Float {
        val perTenth = KEEP_PER_TENTH_AT_NONE + (KEEP_PER_TENTH_AT_FULL - KEEP_PER_TENTH_AT_NONE) * persistence.coerceIn(0f, 1f)
        return perTenth.pow((spacingRatio / .1f).coerceIn(.05f, 10f))
    }

    /** The colour the brush carries after one dab over [under]. */
    fun carry(carried: MixColor, under: MixColor, persistence: Float, spacingRatio: Float): MixColor =
        ColorMixing.carry(carried, under, 1f - keptPerDab(persistence, spacingRatio))

    /** Blending under pen [pressure]: with [byPressure] a light touch blends fully and a full press lays the drawing colour. */
    fun blendingAt(blending: Float, byPressure: Boolean, pressure: Float): Float =
        blending.coerceIn(0f, 1f) * if (byPressure) 1f - pressure.coerceIn(0f, 1f) else 1f

    /** Water as the paint's opacity: 1 when dry, 0 at full water. */
    fun waterOpacity(water: Float): Float = (1f - water.coerceIn(0f, 1f)).pow(WATER_OPACITY_POWER)

    /**
     * Water under pen [pressure]: with [byPressure] and some water, a lighter touch holds more water,
     * all of it at no pressure; a full press keeps [water] as set.
     */
    fun waterAt(water: Float, byPressure: Boolean, pressure: Float): Float {
        val w = water.coerceIn(0f, 1f)
        return if (!byPressure || w <= 0f) w else 1f - (1f - w) * pressure.coerceIn(0f, 1f)
    }

    /** Whether a dab at [pressure] only blurs: below [blurPressure] the brush lays none of its own colour. */
    fun blursOnly(blurPressure: Float, pressure: Float): Boolean = pressure < blurPressure.coerceIn(0f, 1f)

    /** A blur-only dab: the colour the brush carries, as opaque as what it picked up. */
    fun blur(carried: MixColor): MixColor = carried.copy(a = carried.a.coerceIn(0f, 1f))

    /** Share of the shading a Deep dab takes from the carried colour, per unit of its blending. */
    const val DEEP_SHADE = .33f

    /**
     * The straight colour one dab lays down: the drawing colour [paint] against the [carried] colour.
     * [layerAlpha] is the opacity under the brush now, the stroke's own paint included.
     */
    fun paint(paint: MixColor, carried: MixColor, blending: Float, water: Float, keepOpacity: Boolean, layerAlpha: Float = carried.a,
              mode: Int = PaintMixMode.NORMAL): MixColor {
        val b = blending.coerceIn(0f, 1f)
        val blended = mixed(paint, carried, b, PaintMixMode.normalize(mode))
        val blendedAlpha = if (keepOpacity) 1f else (1f - b) + b * maxOf(carried.a, layerAlpha.coerceIn(0f, 1f))
        return blended.copy(a = (blendedAlpha * waterOpacity(water)).coerceIn(0f, 1f))
    }

    /**
     * The colour of [paint] and [carried] at blending [b], by [mode]. Normal: the carried colour takes
     * the share [b], by how much colour it holds. Vivid, Deep and Multiply take up the carried colour
     * faster (1 - (1 - b)^2): Deep also shades toward it, Vivid shades the same but keeps the
     * brightness of the plain mix, and Multiply shades the normal mix by the carried colour.
     */
    private fun mixed(paint: MixColor, carried: MixColor, b: Float, mode: Int): MixColor {
        if (mode == PaintMixMode.NORMAL) return weighted(paint, 1f - b, carried, b)
        val strong = 1f - (1f - b) * (1f - b)
        val share = strong * carried.a.coerceIn(0f, 1f)
        if (mode == PaintMixMode.MULTIPLY) return shade(weighted(paint, 1f - b, carried, b), carried, share)
        val base = weighted(paint, 1f - strong, carried, strong)
        val deep = shade(base, carried, DEEP_SHADE * share)
        if (mode == PaintMixMode.DEEP) return deep
        val top = maxOf(deep.r, deep.g, deep.b)
        val scale = if (top > 1e-4f) (maxOf(base.r, base.g, base.b) / top) else 1f
        return MixColor((deep.r * scale).coerceIn(0f, 1f), (deep.g * scale).coerceIn(0f, 1f), (deep.b * scale).coerceIn(0f, 1f), 1f)
    }

    /** [colour] multiplied by [by], at strength [k]: none at 0, a full multiply at 1. */
    private fun shade(colour: MixColor, by: MixColor, k: Float): MixColor =
        MixColor(colour.r * (1f - k + k * by.r), colour.g * (1f - k + k * by.g), colour.b * (1f - k + k * by.b), 1f)

    /** Colour of [a] and [b] mixed by their weights times their alpha; [a] as-is when neither holds colour. */
    private fun weighted(a: MixColor, aWeight: Float, b: MixColor, bWeight: Float): MixColor {
        val wa = aWeight * a.a.coerceAtLeast(1e-3f)
        val wb = bWeight * b.a
        val total = wa + wb
        if (total <= 1e-6f) return a.copy(a = 1f)
        return ColorMixing.standardMix(a, b, wb / total)
    }

    private fun Float.pow(exponent: Float): Float = Math.pow(toDouble(), exponent.toDouble()).toFloat()
}
