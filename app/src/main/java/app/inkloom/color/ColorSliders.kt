package app.inkloom.color

import kotlin.math.roundToInt

/** The slider sets of the Color Slider palette. */
enum class ColorSliderMode { RGB, HSV, CMYK, LAB, LCH }

/** One slider: its short name and range, in the units it is typed in. */
data class ColorChannel(val name: String, val range: ClosedFloatingPointRange<Float>) {
    fun clamp(value: Float): Float = (value.takeIf { it.isFinite() } ?: range.start).coerceIn(range.start, range.endInclusive)
    fun fraction(value: Float): Float = ((clamp(value) - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    fun at(fraction: Float): Float = range.start + fraction.coerceIn(0f, 1f) * (range.endInclusive - range.start)
}

/**
 * The values a slider set shows for a colour, and the colour a set of values makes. Values are in
 * slider units: 0..255 for RGB, degrees and percent for HSV, percent for CMYK, L*a*b* for Lab;
 * for LCH, OKLCH's lightness in percent, chroma in percent of .4 as CSS counts it, and hue in degrees.
 */
/** How the CMYK sliders turn colours into inks and back: plain arithmetic, or a CMYK profile under preview. */
interface CmykConversion {
    fun toCmyk(argb: Int): Cmyk
    fun fromCmyk(cmyk: Cmyk, alpha: Int): Int
}

object ColorSliders {
    /** Under View > Color profile > Preview with a CMYK profile, the CMYK sliders follow it; null is plain CMYK. */
    @Volatile var cmykConversion: CmykConversion? = null

    private val RGB = listOf(ColorChannel("R", 0f..255f), ColorChannel("G", 0f..255f), ColorChannel("B", 0f..255f))
    private val HSV = listOf(ColorChannel("H", 0f..360f), ColorChannel("S", 0f..100f), ColorChannel("V", 0f..100f))
    private val CMYK = listOf(ColorChannel("C", 0f..100f), ColorChannel("M", 0f..100f), ColorChannel("Y", 0f..100f), ColorChannel("K", 0f..100f))
    private val LAB = listOf(ColorChannel("L", 0f..100f), ColorChannel("a", -128f..127f), ColorChannel("b", -128f..127f))
    private val LCH = listOf(ColorChannel("L", 0f..100f), ColorChannel("C", 0f..OkLch.MAX_CHROMA / OkLch.FULL_CHROMA * 100f), ColorChannel("H", 0f..360f))

    /** Gradient tracks are drawn through this many colours. */
    const val TRACK_STOPS = 13

    fun channels(mode: ColorSliderMode): List<ColorChannel> = when (mode) {
        ColorSliderMode.RGB -> RGB
        ColorSliderMode.HSV -> HSV
        ColorSliderMode.CMYK -> CMYK
        ColorSliderMode.LAB -> LAB
        ColorSliderMode.LCH -> LCH
    }

    fun values(mode: ColorSliderMode, argb: Int): List<Float> = when (mode) {
        ColorSliderMode.RGB -> listOf(ColorSpaces.red(argb), ColorSpaces.green(argb), ColorSpaces.blue(argb)).map(Int::toFloat)
        ColorSliderMode.HSV -> ColorSpaces.toHsv(argb).let { listOf(it.hue, it.saturation * 100f, it.value * 100f) }
        ColorSliderMode.CMYK -> (cmykConversion?.toCmyk(argb) ?: ColorSpaces.toCmyk(argb)).let { listOf(it.cyan, it.magenta, it.yellow, it.black).map { v -> v * 100f } }
        ColorSliderMode.LAB -> ColorSpaces.toLab(argb).let { listOf(it.lightness, it.a, it.b) }
        ColorSliderMode.LCH -> ColorSpaces.toOkLch(argb).let { listOf(it.lightness * 100f, it.chroma / OkLch.FULL_CHROMA * 100f, it.hue) }
    }

    fun color(mode: ColorSliderMode, values: List<Float>, alpha: Int = 255): Int {
        val v = channels(mode).mapIndexed { index, channel -> channel.clamp(values.getOrElse(index) { channel.range.start }) }
        return when (mode) {
            ColorSliderMode.RGB -> ColorSpaces.argb(alpha, v[0].roundToInt(), v[1].roundToInt(), v[2].roundToInt())
            ColorSliderMode.HSV -> ColorSpaces.fromHsv(Hsv(v[0], v[1] / 100f, v[2] / 100f), alpha)
            ColorSliderMode.CMYK -> Cmyk(v[0] / 100f, v[1] / 100f, v[2] / 100f, v[3] / 100f).let { inks ->
                cmykConversion?.fromCmyk(inks, alpha) ?: ColorSpaces.fromCmyk(inks, alpha) }
            ColorSliderMode.LAB -> ColorSpaces.fromLab(Lab(v[0], v[1], v[2]), alpha)
            ColorSliderMode.LCH -> ColorSpaces.fromOkLch(OkLch(v[0] / 100f, v[1] / 100f * OkLch.FULL_CHROMA, v[2]), alpha)
        }
    }

    /** [values] with slider [index] set to [value], clamped to its range. */
    fun with(mode: ColorSliderMode, values: List<Float>, index: Int, value: Float): List<Float> =
        values.mapIndexed { i, current -> if (i == index) channels(mode)[index].clamp(value) else current }

    /**
     * The values to show for [argb]: [current] while it still makes that colour, so a hue on grey
     * or the black of a CMYK mix is not lost to rounding, otherwise the colour's own values.
     */
    fun synced(mode: ColorSliderMode, current: List<Float>?, argb: Int): List<Float> =
        if (current != null && current.size == channels(mode).size && color(mode, current, ColorSpaces.alpha(argb)) == argb) current
        else values(mode, argb)

    /** The colours along slider [index] with the other sliders as they are: the track's gradient. */
    fun track(mode: ColorSliderMode, values: List<Float>, index: Int, stops: Int = TRACK_STOPS): List<Int> {
        val channel = channels(mode)[index]
        return (0 until stops).map { step -> color(mode, with(mode, values, index, channel.at(step / (stops - 1f)))) }
    }

    /** A slider value as typed in its field: whole numbers. */
    fun format(value: Float): String = value.roundToInt().toString()
}
