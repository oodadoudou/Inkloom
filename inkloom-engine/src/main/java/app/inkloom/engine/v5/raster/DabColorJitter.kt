package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.ColorJitterSettings
import kotlin.math.abs

/**
 * How far a colour may stray: hue in degrees either way, saturation and value as fractions either
 * way, and up to [subColor] of the way toward the sub colour.
 */
data class ColorJitterAmounts(
    val hueDegrees: Float = 0f,
    val saturation: Float = 0f,
    val value: Float = 0f,
    val subColor: Float = 0f,
) {
    init {
        require(hueDegrees.isFinite() && hueDegrees in 0f..180f)
        require(listOf(saturation, value, subColor).all { it.isFinite() && it in 0f..1f })
    }

    val shiftsHsv: Boolean get() = hueDegrees > 0f || saturation > 0f || value > 0f
    val isActive: Boolean get() = shiftsHsv || subColor > 0f

    companion object {
        val NONE = ColorJitterAmounts()
    }
}

/** The per-dab amounts of a preset's colour jitter. */
fun ColorJitterSettings.perDab() = ColorJitterAmounts(hueDegrees, saturation, value, subColorMix)

/** The amounts drawn once for a whole stroke. */
fun ColorJitterSettings.perStroke() = ColorJitterAmounts(strokeHueDegrees, strokeSaturation, strokeValue, strokeSubColorMix)

/** Deterministic colour variation: the same key, seed and salt always give the same colour. */
object DabColorJitter {
    /** Salt for the once-per-stroke draw, so it never repeats a dab's. */
    const val STROKE_SALT = 300

    /** CSP's Change target, in its order: Main color and sub color, Main color, Sub color. */
    const val TARGET_BOTH = 0
    const val TARGET_MAIN = 1
    const val TARGET_SUB = 2

    /**
     * [color] moved by up to [amounts]: toward [subColor] and in hue, saturation and value. CSP's
     * Change target picks which colour the hue, saturation and value change: both (the mix),
     * the main colour before it is mixed, or the sub colour it is mixed with. Alpha is kept.
     */
    fun shift(color: Int, subColor: Int, amounts: ColorJitterAmounts, key: Long, seed: Int, salt: Int = 0, target: Int = TARGET_BOTH): Int {
        if (!amounts.isActive) return color
        fun spread(channel: Int) = randomUnit(key, salt + channel, seed) * 2f - 1f
        fun hsvShifted(from: Int): Int {
            if (!amounts.shiftsHsv) return from
            val hsv = toHsv(from)
            val hue = ((hsv[0] + spread(201) * amounts.hueDegrees) % 360f + 360f) % 360f
            val saturation = (hsv[1] + spread(202) * amounts.saturation).coerceIn(0f, 1f)
            val value = (hsv[2] + spread(203) * amounts.value).coerceIn(0f, 1f)
            return (from and ALPHA) or fromHsv(hue, saturation, value)
        }
        val share = randomUnit(key, salt + 204, seed) * amounts.subColor
        return when (target) {
            TARGET_MAIN -> hsvShifted(color).let { main -> if (amounts.subColor > 0f) mix(main, subColor, share) else main }
            // The sub colour only shows through Blend with sub color.
            TARGET_SUB -> if (amounts.subColor > 0f) mix(color, (color and ALPHA) or (hsvShifted(subColor) and 0xffffff), share) else color
            else -> hsvShifted(if (amounts.subColor > 0f) mix(color, subColor, share) else color)
        }
    }

    /** RGB of [from] moved [amount] of the way to [to]; [from]'s alpha is kept. */
    fun mix(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = from ushr shift and 255
            val b = to ushr shift and 255
            return (a + (b - a) * t + .5f).toInt().coerceIn(0, 255) shl shift
        }
        return (from and ALPHA) or channel(16) or channel(8) or channel(0)
    }

    private fun toHsv(color: Int): FloatArray {
        val r = (color ushr 16 and 255) / 255f
        val g = (color ushr 8 and 255) / 255f
        val b = (color and 255) / 255f
        val max = maxOf(r, g, b)
        val delta = max - minOf(r, g, b)
        val hue = when {
            delta == 0f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        return floatArrayOf(hue, if (max == 0f) 0f else delta / max, max)
    }

    /** The RGB bits of an HSV colour, alpha clear. */
    private fun fromHsv(hue: Float, saturation: Float, value: Float): Int {
        val chroma = value * saturation
        val x = chroma * (1f - abs((hue / 60f) % 2f - 1f))
        val m = value - chroma
        val (red, green, blue) = when ((hue / 60f).toInt()) {
            0 -> Triple(chroma, x, 0f); 1 -> Triple(x, chroma, 0f); 2 -> Triple(0f, chroma, x)
            3 -> Triple(0f, x, chroma); 4 -> Triple(x, 0f, chroma); else -> Triple(chroma, 0f, x)
        }
        fun channel(v: Float) = ((v + m) * 255f + .5f).toInt().coerceIn(0, 255)
        return (channel(red) shl 16) or (channel(green) shl 8) or channel(blue)
    }

    private fun randomUnit(sequence: Long, channel: Int, seed: Int): Float {
        var value = sequence xor seed.toLong().shl(32) xor (channel.toLong() * -7046029254386353131L)
        value = (value xor (value ushr 30)) * -4658895280553007687L
        value = (value xor (value ushr 27)) * -7723592293110705685L
        value = value xor (value ushr 31)
        return ((value ushr 40) and 0xffffff).toFloat() / 0xffffff
    }

    private const val ALPHA = 0xff000000.toInt()
}
