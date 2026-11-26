package app.inkloom.engine.v5.tools

/**
 * The Blend tool's Blur: pixels under the brush are softened in place. Colours are blurred
 * premultiplied, so transparent pixels never darken an edge. Pixels are straight ARGB, as
 * [android.graphics.Bitmap.getPixels] gives them.
 */
internal object RasterBlur {
    private const val PASSES = 2
    private const val RADIUS_FACTOR = .2f
    private const val MAX_RADIUS = 24

    /** The blur radius for a brush of [brushRadius] pixels. */
    fun radiusFor(brushRadius: Float): Int =
        (brushRadius * RADIUS_FACTOR + .5f).toInt().coerceIn(1, MAX_RADIUS)

    /** [pixels] ([width] × [height]) box-blurred twice by [radius], close to a Gaussian. Edges repeat. */
    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
        require(width > 0 && height > 0 && pixels.size >= width * height && radius >= 0)
        if (radius == 0) return pixels.copyOf(width * height)
        val channels = Array(4) { IntArray(width * height) }
        for (i in 0 until width * height) {
            val color = pixels[i]
            val alpha = color ushr 24
            channels[0][i] = alpha
            channels[1][i] = (color ushr 16 and 255) * alpha
            channels[2][i] = (color ushr 8 and 255) * alpha
            channels[3][i] = (color and 255) * alpha
        }
        val scratch = IntArray(maxOf(width, height))
        repeat(PASSES) {
            channels.forEach { channel ->
                for (y in 0 until height) boxLine(channel, y * width, 1, width, radius, scratch)
                for (x in 0 until width) boxLine(channel, x, width, height, radius, scratch)
            }
        }
        return IntArray(width * height) { i ->
            val alpha = channels[0][i]
            if (alpha == 0) 0 else {
                fun straight(channel: IntArray) = ((channel[i] + alpha / 2) / alpha).coerceIn(0, 255)
                (alpha shl 24) or (straight(channels[1]) shl 16) or (straight(channels[2]) shl 8) or straight(channels[3])
            }
        }
    }

    /** [destination] moved [weight] of the way to [blurred], premultiplied; [preserveAlpha] keeps the destination's alpha. */
    fun mix(destination: Int, blurred: Int, weight: Float, preserveAlpha: Boolean): Int {
        val t = weight.coerceIn(0f, 1f)
        if (t == 0f) return destination
        val destinationAlpha = destination ushr 24
        val blurredAlpha = blurred ushr 24
        val alpha = destinationAlpha + (blurredAlpha - destinationAlpha) * t
        if (alpha <= 0f) return 0
        fun channel(shift: Int): Int {
            val from = (destination ushr shift and 255) * destinationAlpha
            val to = (blurred ushr shift and 255) * blurredAlpha
            return ((from + (to - from) * t) / alpha + .5f).toInt().coerceIn(0, 255)
        }
        val outAlpha = if (preserveAlpha) destinationAlpha else (alpha + .5f).toInt().coerceIn(0, 255)
        if (outAlpha == 0) return 0
        return (outAlpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** A running box sum along one line of [count] values [stride] apart, starting at [start]. */
    private fun boxLine(values: IntArray, start: Int, stride: Int, count: Int, radius: Int, scratch: IntArray) {
        fun at(index: Int) = values[start + index.coerceIn(0, count - 1) * stride]
        val window = radius * 2 + 1
        var sum = 0
        for (offset in -radius..radius) sum += at(offset)
        for (index in 0 until count) {
            scratch[index] = (sum + window / 2) / window
            sum += at(index + radius + 1) - at(index - radius)
        }
        for (index in 0 until count) values[start + index * stride] = scratch[index]
    }
}
