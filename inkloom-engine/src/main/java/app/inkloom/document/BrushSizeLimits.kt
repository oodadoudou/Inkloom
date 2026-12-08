package app.inkloom.document

import kotlin.math.exp
import kotlin.math.ln

/**
 * The sizes a brush can have, px, in one place: settings, saved brushes, imports and the size bar
 * all read them. Sizes saved before the largest grew from 400 read unchanged.
 */
object BrushSizeLimits {
    const val MIN = .5f
    const val MAX = 5000f
    val RANGE = MIN..MAX

    /**
     * The largest a stroke gets on the page, in the same units: a size kept on screen grows as the
     * view zooms out, up to twice [MAX].
     */
    const val DOCUMENT_MAX = MAX * 2f

    /**
     * The widest dab the paint ops draw, in the page's own pixels. Each dab only touches the page,
     * so a dab wider than the page costs no more than the page; larger requests draw at this size.
     */
    const val MAX_DAB_PIXELS = 32768f

    /** [size] within the limits; a size that is not a number becomes [fallback]. */
    fun clamp(size: Float, fallback: Float = MIN): Float = if (size.isFinite()) size.coerceIn(MIN, MAX) else fallback.coerceIn(MIN, MAX)

    /**
     * The size bar's position (0..1) for [size], on a logarithmic scale: each doubling takes the
     * same length, so 1 px and 1000 px are both easy to set on one bar.
     */
    fun fraction(size: Float): Float = (ln(clamp(size) / MIN) / ln(MAX / MIN)).coerceIn(0f, 1f)

    /** The size at bar position [fraction]. */
    fun size(fraction: Float): Float = clamp(MIN * exp(fraction.coerceIn(0f, 1f) * ln(MAX / MIN)))
}
