package app.inkloom.engine.v5.selection

import app.inkloom.document.StrokePoint

/**
 * CSP's Polyline selection. Each tap places a corner joined to the last one by a straight edge.
 * Tapping the first corner, or double tapping, closes the shape once it has three corners.
 * [hover] is where the pen is now, so the next edge can be drawn before it is placed.
 */
internal data class PolylineSelection(
    val corners: List<StrokePoint> = emptyList(),
    val hover: StrokePoint? = null,
    val lastTapAt: Long? = null,
) {
    /** The corners and then the pen, as the outline to draw. */
    val preview: List<StrokePoint> get() = corners + listOfNotNull(hover)

    fun hovering(point: StrokePoint) = copy(hover = point)
    fun withoutHover() = copy(hover = null)

    /** The result of a tap: the next state, and the finished polygon when the tap closed it. */
    data class Tap(val next: PolylineSelection, val closed: List<StrokePoint>? = null)

    /** A tap at [point] at [atMs]; [near] says whether two points are within a tap of each other. */
    fun tap(point: StrokePoint, atMs: Long, near: (StrokePoint, StrokePoint) -> Boolean): Tap {
        val last = corners.lastOrNull()
        val doubleTap = last != null && lastTapAt != null && atMs - lastTapAt <= DOUBLE_TAP_MS && near(point, last)
        if (corners.size >= 3 && (doubleTap || near(point, corners.first()))) return Tap(PolylineSelection(), corners)
        // A second tap on the same corner adds nothing.
        if (last != null && near(point, last)) return Tap(copy(hover = null, lastTapAt = atMs))
        return Tap(PolylineSelection(corners + point, null, atMs))
    }

    companion object {
        const val DOUBLE_TAP_MS = 300L
    }
}
