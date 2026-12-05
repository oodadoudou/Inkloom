package app.inkloom.ui

import app.inkloom.document.ViewportTransform
import kotlin.math.exp
import kotlin.math.roundToInt

/** CSP's Zoom tool drag: right or up zooms in, left or down zooms out; 200 px is about ×2.7. */
internal object ViewZoomDrag {
    private const val PER_PIXEL = .005f

    fun factor(dx: Float, dy: Float): Float {
        val distance = dx - dy
        return if (!distance.isFinite() || distance == 0f) 1f else exp(distance * PER_PIXEL)
    }

    /** A tap with the Zoom tool steps in; with CSP's zoom out (Alt+Space) or the Zoom out sub tool it steps out (both: in). */
    fun tap(action: ModifierAction, zoomOut: Boolean = false): Float = if ((action == ModifierAction.ZOOM_OUT) != zoomOut) .5f else 2f
}

/**
 * The Rotate tool with Shift: the drag keeps its own unsnapped angle and the view follows it in
 * whole [step]s, landing on multiples of [step].
 */
internal class SteppedRotation(private val step: Float = 15f) {
    private var reached: Float? = null

    fun reset() { reached = null }

    /** The turn to apply now for a drag of [delta] degrees from a view at [current] degrees, in steps of [stepDegrees]. */
    fun drag(current: Float, delta: Float, stepDegrees: Float = step): Float {
        val size = stepDegrees.coerceAtLeast(1f)
        val angle = (reached ?: current) + delta
        reached = angle
        val snapped = (angle / size).roundToInt() * size
        return ViewportTransform.normalizeDegrees(snapped - current)
    }
}
