package app.inkloom.ui

import app.inkloom.document.ViewportTransform
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

/** Zoom tool drag: right or up zooms in, left or down zooms out; 200 px is about ×2.7. */
internal object ViewZoomDrag {
    private const val PER_PIXEL = .005f

    fun factor(dx: Float, dy: Float): Float {
        val distance = dx - dy
        return if (!distance.isFinite() || distance == 0f) 1f else exp(distance * PER_PIXEL)
    }

    /** A tap with the Zoom tool steps in; with the zoom out (Alt+Space) or the Zoom out sub tool it steps out (both: in). */
    fun tap(action: ModifierAction, zoomOut: Boolean = false): Float = if ((action == ModifierAction.ZOOM_OUT) != zoomOut) .5f else 2f
}

/**
 * Two fingers turning the view: it comes to rest for a moment at each multiple of the step, then
 * catches up with the fingers, never jumping.
 */
internal class RotationDetent {
    private var fingers: Float? = null

    fun reset() { fingers = null }

    /** The turn to apply now for fingers turning by [delta] degrees over a view at [current] degrees. */
    fun turn(current: Float, delta: Float, step: Float): Float {
        val rest = minOf(REST, step / 5f)
        val angle = (fingers ?: fingersFor(current, step, rest)) + delta
        fingers = angle
        val stop = (angle / step).roundToInt() * step
        val away = angle - stop
        val shown = when {
            abs(away) <= rest -> 0f
            abs(away) < 2 * rest -> sign(away) * 2 * (abs(away) - rest)
            else -> away
        }
        return ViewportTransform.normalizeDegrees(stop + shown - current)
    }

    /** Where the fingers stand for a view already at [current], so that the first move does not jump. */
    private fun fingersFor(current: Float, step: Float, rest: Float): Float {
        val stop = (current / step).roundToInt() * step
        val shown = current - stop
        return if (shown == 0f || abs(shown) >= 2 * rest) current else stop + sign(shown) * (rest + abs(shown) / 2)
    }

    private companion object {
        /** Degrees to either side of a stop that the view rests at it. */
        const val REST = 2f
    }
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
