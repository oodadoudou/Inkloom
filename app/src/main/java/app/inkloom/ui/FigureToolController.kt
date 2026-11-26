package app.inkloom.ui

import app.inkloom.document.FigureGeometry
import app.inkloom.document.FigureKind
import kotlin.math.hypot

/**
 * CSP's Direct draw: turns shape-tool contacts into figure outlines in surface pixels. Lines,
 * rectangles, ellipses and polygons are dragged and finish on lift. A curve is dragged end to end,
 * then a second contact bends it. A polyline or spline takes one point per contact and ends on a
 * double tap, or closes on a tap at its first point.
 */
internal class FigureToolController {
    /** What the canvas paints after a contact event. */
    sealed interface Step {
        /** Paint [outline] with the brush as a live preview. */
        class Preview(val outline: FloatArray) : Step
        /** Paint [outline] with the brush and keep it. */
        class Commit(val outline: FloatArray) : Step
        /** Nothing on the page; any draft waits for the next contact. */
        data object Idle : Step
    }

    var kind = FigureKind.LINE
        set(value) { if (field != value) { field = value; reset() } }
    var sides = 5
        set(value) { field = value.coerceIn(3, 32) }

    /** Placed points (polyline, spline) or the two ends of a curve being bent. */
    private val placed = ArrayList<Float>()
    private var startX = 0f
    private var startY = 0f
    private var x = 0f
    private var y = 0f
    private var contact = false
    private var lastTapMillis = Long.MIN_VALUE

    /** The figure placed so far, shown between contacts; null when there is none. */
    val draft: FloatArray?
        get() = when {
            contact || placed.size < 4 -> null
            kind == FigureKind.CURVE -> placed.toFloatArray()
            else -> FigureGeometry.through(placed.toFloatArray(), kind == FigureKind.SPLINE, closed = false)
        }

    /** Points placed so far, as x, y pairs. */
    val draftPoints: FloatArray get() = placed.toFloatArray()

    fun down(x: Float, y: Float) {
        contact = true
        startX = x; startY = y; this.x = x; this.y = y
    }

    fun move(x: Float, y: Float): Step {
        if (!contact) return Step.Idle
        this.x = x; this.y = y
        return outline()?.let(Step::Preview) ?: Step.Idle
    }

    /** Ends the contact; [tapRadius] is how far a tap may wander, in surface pixels. */
    fun up(x: Float, y: Float, timeMillis: Long, tapRadius: Float): Step {
        if (!contact) return Step.Idle
        move(x, y)
        contact = false
        val tap = hypot(x - startX, y - startY) <= tapRadius
        return when {
            kind == FigureKind.CURVE -> curveUp(tap)
            kind.pointByPoint -> pointUp(tap, timeMillis, tapRadius)
            tap -> Step.Idle
            else -> outline()?.let(Step::Commit) ?: Step.Idle
        }
    }

    /** The contact was cancelled: nothing is painted and the draft stays. */
    fun cancelContact() { contact = false }

    /** Forgets the contact and the draft. */
    fun reset() {
        placed.clear(); contact = false; lastTapMillis = Long.MIN_VALUE
    }

    private fun curveUp(tap: Boolean): Step {
        if (placed.size == 4) {
            val outline = outline()
            placed.clear()
            return outline?.let(Step::Commit) ?: Step.Idle
        }
        if (!tap) { placed += startX; placed += startY; placed += x; placed += y }
        return Step.Idle
    }

    private fun pointUp(tap: Boolean, timeMillis: Long, tapRadius: Float): Step {
        val count = placed.size / 2
        val near = tapRadius * 2f
        val closes = count >= 3 && hypot(x - placed[0], y - placed[1]) <= near
        val doubleTap = tap && count >= 1 && timeMillis - lastTapMillis <= DOUBLE_TAP_MS &&
            hypot(x - placed[placed.size - 2], y - placed[placed.size - 1]) <= near
        lastTapMillis = if (tap) timeMillis else Long.MIN_VALUE
        return when {
            closes -> finish(closed = true)
            doubleTap -> if (count >= 2) finish(closed = false) else { reset(); Step.Idle }
            else -> { placed += x; placed += y; Step.Idle }
        }
    }

    private fun finish(closed: Boolean): Step {
        val outline = FigureGeometry.through(placed.toFloatArray(), kind == FigureKind.SPLINE, closed)
        reset()
        return Step.Commit(outline)
    }

    /** The figure with the contact where it is now, or null while it is too small to show. */
    private fun outline(): FloatArray? = when {
        kind == FigureKind.CURVE && placed.size == 4 -> FigureGeometry.curve(placed[0], placed[1], placed[2], placed[3], x, y)
        kind == FigureKind.CURVE -> if (hypot(x - startX, y - startY) < 1f) null else floatArrayOf(startX, startY, x, y)
        kind.pointByPoint -> if (placed.isEmpty()) null
            else FigureGeometry.through((placed + listOf(x, y)).toFloatArray(), kind == FigureKind.SPLINE, closed = false)
        kind == FigureKind.LINE -> if (hypot(x - startX, y - startY) < 1f) null else FigureGeometry.dragged(kind, startX, startY, x, y, sides)
        else -> if (kotlin.math.abs(x - startX) < 1f || kotlin.math.abs(y - startY) < 1f) null
            else FigureGeometry.dragged(kind, startX, startY, x, y, sides)
    }

    private companion object {
        const val DOUBLE_TAP_MS = 350L
    }
}
