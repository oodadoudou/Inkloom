package app.inkloom.color

import app.inkloom.document.OkLab
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** HSV: hue in degrees 0..360, saturation and value 0..1. */
data class Hsv(val hue: Float, val saturation: Float, val value: Float)

/** Device CMYK, each ink 0..1, as the Color Slider palette shows it without an output profile. */
data class Cmyk(val cyan: Float, val magenta: Float, val yellow: Float, val black: Float)

/** CIE L*a*b* under D50, as ICC profiles use: L 0..100, a and b about −128..127. */
data class Lab(val lightness: Float, val a: Float, val b: Float)

/**
 * OKLCH, the polar form of OKLab: lightness 0..1 as the eye sees it, chroma from 0 for grey to about
 * [MAX_CHROMA], hue in degrees 0..360. Turning the hue leaves the lightness seen as it was.
 */
data class OkLch(val lightness: Float, val chroma: Float, val hue: Float) {
    companion object {
        /** Just above the most colourful sRGB colour. */
        const val MAX_CHROMA = .325f
        /** The chroma that CSS counts as 100 %. */
        const val FULL_CHROMA = .4f
        /** Chroma below this is grey: its hue is rounding, not colour. */
        const val GREY = .002f
    }
}

/**
 * Conversions between packed sRGB colours (ARGB ints) and the spaces of the Color Slider palette.
 * Results that fall outside sRGB are clipped; alpha is carried through unchanged.
 */
object ColorSpaces {
    fun alpha(argb: Int): Int = argb ushr 24 and 255
    fun red(argb: Int): Int = argb ushr 16 and 255
    fun green(argb: Int): Int = argb ushr 8 and 255
    fun blue(argb: Int): Int = argb and 255

    fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (red.coerceIn(0, 255) shl 16) or (green.coerceIn(0, 255) shl 8) or blue.coerceIn(0, 255)

    private fun channel(unit: Float): Int = (unit.takeIf { it.isFinite() } ?: 0f).times(255f).roundToInt().coerceIn(0, 255)

    private fun fromUnits(alpha: Int, r: Float, g: Float, b: Float): Int = argb(alpha, channel(r), channel(g), channel(b))

    fun toHsv(argb: Int): Hsv {
        val r = red(argb) / 255f; val g = green(argb) / 255f; val b = blue(argb) / 255f
        val high = max(r, max(g, b)); val low = min(r, min(g, b)); val chroma = high - low
        val hue = when {
            chroma <= 0f -> 0f
            high == r -> 60f * (((g - b) / chroma) % 6f)
            high == g -> 60f * ((b - r) / chroma + 2f)
            else -> 60f * ((r - g) / chroma + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return Hsv(hue, if (high <= 0f) 0f else chroma / high, high)
    }

    fun fromHsv(hsv: Hsv, alpha: Int = 255): Int {
        val h = ((hsv.hue % 360f) + 360f) % 360f / 60f
        val s = hsv.saturation.coerceIn(0f, 1f); val v = hsv.value.coerceIn(0f, 1f)
        val chroma = v * s
        val x = chroma * (1f - abs(h % 2f - 1f))
        val (r, g, b) = when (h.toInt()) {
            0 -> Triple(chroma, x, 0f); 1 -> Triple(x, chroma, 0f); 2 -> Triple(0f, chroma, x)
            3 -> Triple(0f, x, chroma); 4 -> Triple(x, 0f, chroma); else -> Triple(chroma, 0f, x)
        }
        val m = v - chroma
        return fromUnits(alpha, r + m, g + m, b + m)
    }

    fun toCmyk(argb: Int): Cmyk {
        val r = red(argb) / 255f; val g = green(argb) / 255f; val b = blue(argb) / 255f
        val black = 1f - max(r, max(g, b))
        if (black >= 1f) return Cmyk(0f, 0f, 0f, 1f)
        val rest = 1f - black
        return Cmyk((rest - r) / rest, (rest - g) / rest, (rest - b) / rest, black)
    }

    fun fromCmyk(cmyk: Cmyk, alpha: Int = 255): Int {
        val k = 1f - cmyk.black.coerceIn(0f, 1f)
        return fromUnits(alpha, (1f - cmyk.cyan.coerceIn(0f, 1f)) * k, (1f - cmyk.magenta.coerceIn(0f, 1f)) * k,
            (1f - cmyk.yellow.coerceIn(0f, 1f)) * k)
    }

    fun toLab(argb: Int): Lab {
        val r = linear(red(argb) / 255f); val g = linear(green(argb) / 255f); val b = linear(blue(argb) / 255f)
        val x = (.4360747f * r + .3850649f * g + .1430804f * b) / WHITE_X
        val y = .2225045f * r + .7168786f * g + .0606169f * b
        val z = (.0139322f * r + .0971045f * g + .7141733f * b) / WHITE_Z
        val fx = labF(x); val fy = labF(y); val fz = labF(z)
        return Lab(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
    }

    fun fromLab(lab: Lab, alpha: Int = 255): Int {
        val fy = (lab.lightness.coerceIn(0f, 100f) + 16f) / 116f
        val fx = fy + lab.a / 500f
        val fz = fy - lab.b / 200f
        val x = labInverse(fx) * WHITE_X; val y = labInverse(fy); val z = labInverse(fz) * WHITE_Z
        val r = 3.1338561f * x - 1.6168667f * y - .4906146f * z
        val g = -.9787684f * x + 1.9161415f * y + .0334540f * z
        val b = .0719453f * x - .2289914f * y + 1.4052427f * z
        return fromUnits(alpha, encoded(r), encoded(g), encoded(b))
    }

    fun toOkLch(argb: Int): OkLch {
        val lab = FloatArray(3)
        OkLab.fromLinear(linear(red(argb) / 255f), linear(green(argb) / 255f), linear(blue(argb) / 255f), lab)
        val chroma = hypot(lab[1], lab[2])
        val hue = Math.toDegrees(atan2(lab[2], lab[1]).toDouble()).toFloat().let { if (it < 0f) it + 360f else it }
        return OkLch(lab[0].coerceIn(0f, 1f), chroma, if (chroma < OkLch.GREY) 0f else hue)
    }

    /** A colour outside sRGB keeps its lightness and hue and loses the chroma the screen cannot show. */
    fun fromOkLch(lch: OkLch, alpha: Int = 255): Int {
        val rgb = FloatArray(3)
        val radians = Math.toRadians(lch.hue.toDouble())
        val chroma = lch.chroma.coerceAtLeast(0f)
        OkLab.toDisplayable(lch.lightness.coerceIn(0f, 1f), chroma * cos(radians).toFloat(), chroma * sin(radians).toFloat(), rgb)
        return fromUnits(alpha, encoded(rgb[0]), encoded(rgb[1]), encoded(rgb[2]))
    }

    /** The most chroma the screen shows at [lightness] and [hue] (degrees). */
    fun maxChroma(lightness: Float, hue: Float): Float {
        if (lightness <= 0f || lightness >= 1f) return 0f
        val radians = Math.toRadians(hue.toDouble())
        val rgb = FloatArray(3)
        return OkLch.MAX_CHROMA * OkLab.displayableShare(lightness, OkLch.MAX_CHROMA * cos(radians).toFloat(), OkLch.MAX_CHROMA * sin(radians).toFloat(), rgb)
    }

    /** "RRGGBB" in upper case, without alpha. */
    fun hex(argb: Int): String = "%06X".format(argb and 0xFFFFFF)

    /** Reads "RRGGBB", "#RRGGBB" or the short "RGB"; the colour keeps [alpha]. Null when it isn't hex. */
    fun parseHex(text: String, alpha: Int = 255): Int? {
        val digits = text.trim().removePrefix("#")
        val full = when (digits.length) {
            3 -> digits.map { "$it$it" }.joinToString("")
            6 -> digits
            else -> return null
        }
        val rgb = full.toIntOrNull(16) ?: return null
        return (alpha.coerceIn(0, 255) shl 24) or rgb
    }

    private const val WHITE_X = .96422f
    private const val WHITE_Z = .82521f
    private const val EPSILON = 216f / 24389f
    private const val KAPPA = 24389f / 27f

    private fun linear(c: Float): Float = if (c <= .04045f) c / 12.92f else ((c + .055f) / 1.055f).pow(2.4f)
    private fun encoded(c: Float): Float {
        val v = c.coerceIn(0f, 1f)
        return if (v <= .0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - .055f
    }
    private fun labF(t: Float): Float = if (t > EPSILON) Math.cbrt(t.toDouble()).toFloat() else (KAPPA * t + 16f) / 116f
    private fun labInverse(f: Float): Float = (f * f * f).let { cube -> if (cube > EPSILON) cube else (116f * f - 16f) / KAPPA }
}
