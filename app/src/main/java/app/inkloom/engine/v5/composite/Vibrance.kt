package app.inkloom.engine.v5.composite

import kotlin.math.abs

/**
 * Vibrance: saturation that goes mostly to muted colours, little to vivid ones and less to skin.
 * Published descriptions agree on that much and none gives the formula, so this is our own:
 *
 * A colour's saturation s is how far it lies from the grey of its luma to the edge of what the
 * screen can show, 1 on that edge. An amount v moves it to s + v s (1 - s): muted colours by up to
 * the whole amount, a colour on the edge not at all, so nothing clips and the order of colours stays.
 * Luma and hue stay as they are. Orange hues, where skin lies, take part of the amount.
 */
internal object Vibrance {
    /** [amount] and [saturation] are -1..1; saturation acts on all colours alike. Writes [out]; extended values pass through. */
    fun apply(red: Float, green: Float, blue: Float, amount: Float, saturation: Float, out: FloatArray) {
        val luma = RED * red + GREEN * green + BLUE * blue
        val reach = maxOf(share(red, luma), share(green, luma), share(blue, luma))
        if (reach <= 0f) { out[0] = red; out[1] = green; out[2] = blue; return }
        val vivid = 1f + amount * skinWeight(red, green, blue) * (1f - reach).coerceAtLeast(0f)
        var scale = vivid * (1f + saturation)
        // Stop at the edge of the screen's range rather than clip a channel, which would shift the hue.
        if (scale > 1f) scale = minOf(scale, maxOf(1f, 1f / reach))
        out[0] = luma + (red - luma) * scale
        out[1] = luma + (green - luma) * scale
        out[2] = luma + (blue - luma) * scale
    }

    /** The part of the way from grey to the edge of 0..1 that [channel] has gone. */
    private fun share(channel: Float, luma: Float): Float = when {
        channel > luma -> if (luma < 1f) (channel - luma) / (1f - luma) else 0f
        channel < luma -> if (luma > 0f) (luma - channel) / luma else 0f
        else -> 0f
    }

    /** 1 away from skin hues, [SKIN_SHARE] from 15 to 50 degrees, with an even slope to each side. */
    fun skinWeight(red: Float, green: Float, blue: Float): Float {
        val high = maxOf(red, green, blue); val low = minOf(red, green, blue)
        if (high != red || high <= low) return 1f
        val hue = 60f * (green - blue) / (high - low)
        val away = (abs(hue - SKIN_HUE) - SKIN_HALF_WIDTH) / SKIN_SLOPE
        return if (away >= 1f) 1f else SKIN_SHARE + (1f - SKIN_SHARE) * away.coerceAtLeast(0f)
    }

    private const val RED = .2126f
    private const val GREEN = .7152f
    private const val BLUE = .0722f
    private const val SKIN_HUE = 32.5f
    private const val SKIN_HALF_WIDTH = 17.5f
    private const val SKIN_SLOPE = 10f
    private const val SKIN_SHARE = .3f
}
