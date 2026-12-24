package app.inkloom.engine.v5.tools

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How much of a blend brush acts at each pixel round its centre, 0..1. A round tip is full inside
 * its hard part and falls off in a bell from there to the rim; an image tip gives its own coverage.
 */
internal class BlendDab(radius: Float, val hardness: Float, tip: RasterBlendTip?) {
    /** Pixels from the middle one to each side; the dab is [side] pixels wide and high. */
    val reach: Int = (radius + .5f).toInt().coerceAtLeast(0)
    val side: Int get() = reach * 2 + 1
    val coverage: FloatArray = FloatArray(side * side)

    init {
        if (tip == null) round(radius) else image(radius, tip)
    }

    private fun round(radius: Float) {
        val hard = hardness.coerceIn(0f, 1f) * radius
        for (y in 0..reach) for (x in 0..reach) {
            val distance = sqrt((x * x + y * y).toFloat())
            // The rim is one pixel wide at least, so a hard tip keeps a smooth outline.
            val value = if (radius - hard < 1f) (radius + .5f - distance).coerceIn(0f, 1f)
                else bell((distance - hard) / (radius - hard))
            for (row in intArrayOf(reach - y, reach + y)) {
                coverage[row * side + reach - x] = value
                coverage[row * side + reach + x] = value
            }
        }
        coverage[reach * side + reach] = maxOf(coverage[reach * side + reach], minOf(1f, radius * 2f))
    }

    private fun image(radius: Float, tip: RasterBlendTip) {
        val radians = Math.toRadians(tip.rotationDegrees.toDouble())
        val cosine = cos(radians).toFloat()
        val sine = sin(radians).toFloat()
        val radiusX = (radius * tip.aspect).coerceAtLeast(.125f)
        val level = tip.mask.levelForOutput(radiusX * 2f, radius * 2f)
        for (y in -reach..reach) for (x in -reach..reach) {
            val localX = x * cosine + y * sine
            val localY = -x * sine + y * cosine
            if (abs(localX) > radiusX + 1f || abs(localY) > radius + 1f) continue
            coverage[(y + reach) * side + x + reach] =
                tip.mask.coverageAtPixel(localX, localY, radiusX, radius, cosine, sine, level).coerceIn(0f, 1f)
        }
    }

    companion object {
        private const val BELL_POWER = 1.5

        /** The soft rim's fall-off: 1 at [t] 0, 0 at 1 and beyond. */
        fun bell(t: Float): Float = when {
            t <= 0f -> 1f
            t >= 1f -> 0f
            else -> (.5 + .5 * cos(PI * t)).pow(BELL_POWER).toFloat()
        }
    }
}
