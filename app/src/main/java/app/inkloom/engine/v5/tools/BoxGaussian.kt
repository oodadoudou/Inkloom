package app.inkloom.engine.v5.tools

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * One box of a three-pass Gaussian blur: [radius] whole pixels on each side of the centre and one
 * more pixel on each side that counts for [edge] (0–1). The fractional edge lets three passes hit
 * any sigma, where whole boxes only reach a few (the "extended box" of Gwosdek et al. 2011, as
 * described in Getreuer's survey of Gaussian convolution, IPOL 2013).
 */
internal data class BoxGaussian(val radius: Int, val edge: Float) {
    init { require(radius >= 0 && edge in 0f..1f) { "Box blur is out of range" } }

    /** How far one pass reads. */
    val reach: Int get() = if (edge > 0f) radius + 1 else radius

    /** How far the whole blur reads. */
    val halo: Int get() = reach * PASSES

    /** Blurs a [channels]-interleaved [width] × [height] plane in place; outside it counts as zero. */
    fun blur(plane: FloatArray, width: Int, height: Int, channels: Int) {
        if (reach == 0) return
        val scratch = FloatArray(plane.size)
        repeat(PASSES) {
            pass(plane, scratch, width, height, channels, horizontal = true)
            pass(scratch, plane, width, height, channels, horizontal = false)
        }
    }

    private fun pass(from: FloatArray, to: FloatArray, width: Int, height: Int, channels: Int, horizontal: Boolean) {
        val extent = if (horizontal) width else height; val lines = if (horizontal) height else width
        val step = (if (horizontal) 1 else width) * channels; val scale = 1f / (radius * 2 + 1 + edge * 2f)
        val sums = FloatArray(channels)
        for (line in 0 until lines) {
            val start = (if (horizontal) line * width else line) * channels
            sums.fill(0f)
            for (k in 0..minOf(radius, extent - 1)) for (c in 0 until channels) sums[c] += from[start + k * step + c]
            for (position in 0 until extent) {
                val at = start + position * step
                val before = position - radius - 1; val after = position + radius + 1
                for (c in 0 until channels) {
                    var value = sums[c]
                    if (edge > 0f) {
                        if (before >= 0) value += edge * from[start + before * step + c]
                        if (after < extent) value += edge * from[start + after * step + c]
                    }
                    to[at + c] = value * scale
                }
                val leaving = position - radius
                if (leaving >= 0) for (c in 0 until channels) sums[c] -= from[start + leaving * step + c]
                if (after < extent) for (c in 0 until channels) sums[c] += from[start + after * step + c]
            }
        }
    }

    companion object {
        const val PASSES = 3

        /** The box whose three passes spread exactly as a Gaussian of [sigma] pixels. */
        fun ofSigma(sigma: Float): BoxGaussian {
            require(sigma.isFinite() && sigma >= 0f) { "Blur must be a positive number" }
            val variance = sigma.toDouble() * sigma / PASSES
            val radius = floor((sqrt(12.0 * variance + 1.0) - 1.0) / 2.0).toInt()
            val next = (radius + 1).toDouble()
            val edge = (2 * radius + 1) * (radius * next - 3.0 * variance) / (6.0 * (variance - next * next))
            return BoxGaussian(radius, edge.toFloat().coerceIn(0f, 1f))
        }

        /** Three passes of a box [radius] pixels to each side, which may be a fraction. */
        fun ofRadius(radius: Float): BoxGaussian {
            require(radius.isFinite() && radius >= 0f) { "Blur must be a positive number" }
            val whole = floor(radius).toInt()
            return BoxGaussian(whole, radius - whole)
        }
    }
}
