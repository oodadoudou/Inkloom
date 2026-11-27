package app.inkloom.document

import kotlin.math.pow
import kotlin.math.roundToInt

/** Global pen pressure settings fitted to test strokes: where pressure starts, where it is full, and the curve. */
data class PressureFit(val minimumInput: Float, val maximumInput: Float, val responseCurve: List<Float>)

/**
 * CSP's Pen pressure settings > Adjust by drawing. The lightest pressures the strokes used become
 * the onset and the firmest become full pressure, so the whole of the user's own range is used; the
 * curve then sends their usual (median) pressure to the middle of the output.
 */
object PressureCalibrationFit {
    /** Fewer raw samples than this (about one short stroke) are not enough to fit. */
    const val MINIMUM_SAMPLES = 24
    private const val LOW_SHARE = .02f
    private const val HIGH_SHARE = .98f
    /** The onset sits a little under the lightest pressure so the lightest strokes still mark. */
    private const val ONSET_MARGIN = .02f
    private const val MINIMUM_SPAN = .05f
    /** A median this close to the middle keeps the curve straight. */
    private const val LINEAR_TOLERANCE = .03f
    private val MEDIAN_RANGE = .15f..0.85f

    fun fit(raw: FloatArray, sensitivity: Float = 1f): PressureFit? {
        val values = raw.filter { it.isFinite() && it > 0f && it <= 1f }.sorted()
        if (values.size < MINIMUM_SAMPLES) return null
        fun share(p: Float) = values[((values.size - 1) * p).roundToInt()]
        val minimum = (share(LOW_SHARE) - ONSET_MARGIN).coerceIn(0f, 1f - MINIMUM_SPAN)
        val maximum = share(HIGH_SHARE).coerceIn(minimum + MINIMUM_SPAN, 1f)
        val normalized = ((share(.5f) - minimum) / (maximum - minimum)).coerceIn(0f, 1f)
        val median = normalized.toDouble().pow(1.0 / sensitivity.coerceIn(.25f, 2.5f)).toFloat()
        val curve = if (kotlin.math.abs(median - .5f) <= LINEAR_TOLERANCE) PressureResponseCurve.LINEAR
            else listOf(0f, 0f, median.coerceIn(MEDIAN_RANGE), .5f, 1f, 1f)
        return PressureFit(minimum, maximum, PressureResponseCurve.normalize(curve))
    }
}
