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
     * Amount or density of paint [share] under [pressure] where the canvas colour weighs [canvasWeight]
     * ([stretchCanvasWeight]). The start of a stroke is the drawing colour as far as the pressure gives
     * paint; a brush that holds no paint of its own has none to start with.
     */
    fun stretched(share: Float, pressure: Float, canvasWeight: Float): Float =
        if (share <= 0f) 0f else pressure * (1f - (1f - share) * canvasWeight)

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

    /**
     * The most opacity a stroke that only moves colours may lay over a pixel of the layer holding
     * [under], with the brush carrying [moved]. Strokes are laid over the layer, so colour moved onto
     * see-through paint of the same colour would add to it and darken it dab by dab; it may only make
     * up what the pixel lacks of the carried opacity, or cover a different colour. Opaque paint
     * cannot get denser and takes the full stroke.
     */
    fun movedCeiling(moved: MixColor, under: MixColor): Float {
        val lacking = if (moved.a <= under.a) 0f else (moved.a - under.a) / (1f - under.a)
        val difference = if (under.a <= 0f) 0f else
            maxOf(kotlin.math.abs(moved.r - under.r), kotlin.math.abs(moved.g - under.g), kotlin.math.abs(moved.b - under.b))
        val seeThrough = maxOf(lacking, (difference * MOVED_COLOUR_GAIN).coerceAtMost(1f) * moved.a)
        val opaque = ((under.a - MOVED_OPAQUE_FROM) / (1f - MOVED_OPAQUE_FROM)).coerceIn(0f, 1f)
        return seeThrough + (1f - seeThrough) * opaque
    }

    /** How fast a colour difference lets a moved colour cover see-through paint, and the opacity from which paint starts to count as opaque. */
    private const val MOVED_COLOUR_GAIN = 8f
    private const val MOVED_OPAQUE_FROM = .9f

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
 * transparent the paint is where nothing opaque lies under it), Persistence (how long the brush
 * keeps the colour it picked up) and Keep opacity (the stroke builds up its opacity as it goes
 * instead of settling). The brush samples the layer as it was before the stroke, just ahead of
 * itself, and, for half, its own fresh paint, as half of a moving brush lies on paint it has just
 * laid: so over one colour a stroke settles short of the share its first touch takes, and the
 * colour it carries trails out behind it. Water thins only the paint: over an opaque layer a
 * stroke stays opaque, over nothing it settles at the water's opacity, and over half-transparent
 * paint in between. Every formula is one function here, matched against reference strokes.
 */
/** How a paint-blend brush joins the colour it carries to its drawing colour (WetMixSettings.paintMode). */
object PaintMixMode {
    const val NORMAL = 0
    /** Takes up much more of the carried colour than Normal. */
    const val VIVID = 1
    /** Takes up the carried colour readily and darkens toward it. */
    const val DEEP = 2
    /** Shades the paint by the carried colour, as pigments layered over each other. */
    const val MULTIPLY = 3

    fun normalize(value: Int): Int = value.coerceIn(NORMAL, MULTIPLY)
}

/**
 * Which of the reference app's paint tools a paint blend brush mixes like. The same Blending takes
 * up the carried colour at different rates in each.
 */
object PaintTool {
    /** Takes up the carried colour quickly; also how a brush with no tool set mixes. */
    const val WATERCOLOR = 0
    /** Takes up the carried colour more slowly and always lays some paint of its own. */
    const val BRUSH = 1

    fun normalize(value: Int?): Int = if (value == BRUSH) BRUSH else WATERCOLOR
}

object PaintBlending {
    /** Share of its carried colour the brush keeps per dab a tenth of the brush apart, at Persistence 0 and 100%. */
    const val KEEP_PER_TENTH_AT_NONE = .85f
    const val KEEP_PER_TENTH_AT_FULL = .93f
    /**
     * Where the brush picks up, in brush radii: a disc [PICKUP_REACH] wide centred [PICKUP_AHEAD]
     * ahead along the stroke, so the colour under a stroke starts to show just before the brush
     * reaches it, as in the reference strokes.
     */
    const val PICKUP_AHEAD = 1.4f
    const val PICKUP_REACH = .5f
    /** Share of what the brush samples that is its own fresh paint: half of a moving brush lies on paint it has just laid. */
    const val OWN_PICKUP = .5f
    /** Normal: at its first touch the brush takes 1 - (1 - Blending) to this power of the colour under it. */
    const val NORMAL_SHARE_POWER = 2.1f
    /**
     * Normal for the brush tool ([PaintTool.BRUSH]): 1 - (1 - Blending) to this power, never more
     * than [BRUSH_SHARE_LIMIT]. Matched against the reference brush at Blending 30, 51, 83 and 100%.
     */
    const val BRUSH_SHARE_POWER = 1.45f
    const val BRUSH_SHARE_LIMIT = .925f
    /**
     * Vivid: its share of the carried colour is Normal's to this power. The reference strokes fit
     * .2 for grey and black paint and want less for coloured pairs and white over green; .25 keeps
     * the worst of them lowest.
     */
    const val VIVID_SHARE_POWER = .25f
    /** Keep opacity: the share of the way to full opacity a dab a tenth of the brush on goes, at the paint's opacity to a power. */
    const val KEEP_OPACITY_BUILD = .072f
    const val KEEP_OPACITY_BUILD_POWER = 1.4f

    /** Share of the carried colour kept per dab [spacingRatio] apart. */
    fun keptPerDab(persistence: Float, spacingRatio: Float): Float {
        val perTenth = KEEP_PER_TENTH_AT_NONE + (KEEP_PER_TENTH_AT_FULL - KEEP_PER_TENTH_AT_NONE) * persistence.coerceIn(0f, 1f)
        return perTenth.pow((spacingRatio / .1f).coerceIn(.05f, 10f))
    }

    /** The colour the brush carries after one dab that sampled [sampled]. */
    fun carry(carried: MixColor, sampled: MixColor, persistence: Float, spacingRatio: Float): MixColor =
        ColorMixing.carry(carried, sampled, 1f - keptPerDab(persistence, spacingRatio))

    /** The layer's opacity as the brush carries it after one more dab over opacity [under]. */
    fun carryOpacity(carried: Float, under: Float, persistence: Float, spacingRatio: Float): Float =
        carried + (under - carried) * (1f - keptPerDab(persistence, spacingRatio))

    /** What the brush samples: the layer under it and, for [OWN_PICKUP], its own fresh paint, each by how opaque it is. */
    fun pickup(under: MixColor, own: MixColor): MixColor {
        val underWeight = (1f - OWN_PICKUP) * under.a.coerceIn(0f, 1f)
        val ownWeight = OWN_PICKUP * own.a.coerceIn(0f, 1f)
        val total = underWeight + ownWeight
        if (total <= 1e-6f) return MixColor.CLEAR
        fun channel(u: Float, o: Float) = (u * underWeight + o * ownWeight) / total
        return MixColor(channel(under.r, own.r), channel(under.g, own.g), channel(under.b, own.b), total)
    }

    /** Vivid's share of the carried colour at [blending]: Normal's to a power below 1, so even a little blending takes up most of it. */
    fun vividShare(blending: Float): Float = normalShare(blending).pow(VIVID_SHARE_POWER)

    /** Normal's share of the carried colour at [blending], for the paint [tool] ([PaintTool]). */
    fun normalShare(blending: Float, tool: Int = PaintTool.WATERCOLOR): Float {
        val b = blending.coerceIn(0f, 1f)
        return if (PaintTool.normalize(tool) == PaintTool.BRUSH) minOf(BRUSH_SHARE_LIMIT, 1f - (1f - b).pow(BRUSH_SHARE_POWER))
        else 1f - (1f - b).pow(NORMAL_SHARE_POWER)
    }

    /**
     * With Blending by pressure, how far below a full press the brush blends toward fully: the share
     * of the way from Blending to 1 at no pressure. The reference app keeps the set Blending at a
     * full press (measured); how much more a light touch blends is not measured yet, so this is a guess.
     */
    const val BLENDING_PRESSURE_REACH = 1f

    /**
     * Blending under pen [pressure]: with [byPressure] a full press keeps [blending] and a lighter
     * touch blends more, toward fully at the lightest touch.
     */
    fun blendingAt(blending: Float, byPressure: Boolean, pressure: Float): Float {
        val b = blending.coerceIn(0f, 1f)
        return if (!byPressure) b else b + (1f - b) * (1f - pressure.coerceIn(0f, 1f)) * BLENDING_PRESSURE_REACH
    }

    /** Water's opacity curve, matched against strokes over an empty layer: (water, opacity) pairs, straight between them. */
    private val WATER_OPACITY = floatArrayOf(0f, 1f, .15f, .902f, .3f, .776f, .5f, .56f, .7f, .295f, .85f, .11f, 1f, 0f)

    /** Water as the paint's opacity: 1 when dry, 0 at full water; a stroke over an empty layer settles at it. */
    fun waterOpacity(water: Float): Float {
        val w = water.coerceIn(0f, 1f)
        var i = 2
        while (i < WATER_OPACITY.size - 2 && WATER_OPACITY[i] < w) i += 2
        val t = (w - WATER_OPACITY[i - 2]) / (WATER_OPACITY[i] - WATER_OPACITY[i - 2])
        return WATER_OPACITY[i - 1] + (WATER_OPACITY[i + 1] - WATER_OPACITY[i - 1]) * t
    }

    /**
     * Keep opacity: the opacity a stroke has built after one more dab [spacingRatio] on, of paint as
     * opaque as [paintOpacity]; the more water, the slower it builds.
     */
    fun builtOpacity(built: Float, paintOpacity: Float, spacingRatio: Float): Float {
        val perTenth = 1f - KEEP_OPACITY_BUILD * paintOpacity.coerceIn(0f, 1f).pow(KEEP_OPACITY_BUILD_POWER)
        return 1f - (1f - built.coerceIn(0f, 1f)) * perTenth.pow((spacingRatio / .1f).coerceIn(.05f, 10f))
    }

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
     * [cover] is the layer's opacity under the brush as the brush carries it: the paint is as opaque
     * as its water lets it be over nothing, and fully so over an opaque layer. [tool] ([PaintTool])
     * sets Normal's share.
     */
    fun paint(paint: MixColor, carried: MixColor, blending: Float, water: Float, cover: Float = carried.a,
              mode: Int = PaintMixMode.NORMAL, tool: Int = PaintTool.WATERCOLOR): MixColor {
        val blended = mixed(paint, carried, blending.coerceIn(0f, 1f), PaintMixMode.normalize(mode), tool)
        val opacity = waterOpacity(water)
        return blended.copy(a = (opacity + (1f - opacity) * cover.coerceIn(0f, 1f)).coerceIn(0f, 1f))
    }

    /**
     * The colour of [paint] and [carried] at blending [b], by [mode]. Normal: the carried colour takes
     * the share [normalShare], by how much colour it holds; Vivid the larger share [vividShare].
     * Deep and Multiply take up the carried colour faster (1 - (1 - b)^2): Deep also shades toward
     * it, and Multiply shades the plain mix by the carried colour.
     */
    private fun mixed(paint: MixColor, carried: MixColor, b: Float, mode: Int, tool: Int): MixColor {
        if (mode == PaintMixMode.NORMAL) return normalShare(b, tool).let { weighted(paint, 1f - it, carried, it) }
        if (mode == PaintMixMode.VIVID) return vividShare(b).let { weighted(paint, 1f - it, carried, it) }
        val strong = 1f - (1f - b) * (1f - b)
        val share = strong * carried.a.coerceIn(0f, 1f)
        if (mode == PaintMixMode.MULTIPLY) return shade(weighted(paint, 1f - b, carried, b), carried, share)
        val base = weighted(paint, 1f - strong, carried, strong)
        return shade(base, carried, DEEP_SHADE * share)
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
