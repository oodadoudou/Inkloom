package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint

/**
 * Editing a pressure curve by hand, in normalized graph space (x = pressure, y = response, both 0..1).
 *
 * The stored form keeps [EditorCurves]' contract: linear is the empty list. The editable form always
 * has both end points, so a user can drag them. Every operation returns a new list.
 */
object PressureCurveEditing {
    /** A curve never holds more points than this; taps beyond it only grab the nearest point. */
    const val MAX_POINTS = 12

    /** How far past the graph's edge (as a share of the graph) an inner point is dragged to remove it. */
    const val REMOVE_MARGIN = .12f

    private val IDENTITY = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(1f, 1f))

    /** The points to show and drag: the empty (linear) curve becomes its two end points. */
    fun editable(stored: List<BrushCurvePoint>): List<BrushCurvePoint> = stored.ifEmpty { IDENTITY }

    /** The points to save: the plain diagonal is linear again, so presets keep matching it. */
    fun stored(points: List<BrushCurvePoint>): List<BrushCurvePoint> = if (points == IDENTITY) emptyList() else points

    /** The index of the point within [radius] of ([x], [y]) in graph units, nearest first, or null. */
    fun pointNear(points: List<BrushCurvePoint>, x: Float, y: Float, radius: Float): Int? {
        val nearest = points.indices.minByOrNull { distanceSquared(points[it], x, y) } ?: return null
        return nearest.takeIf { distanceSquared(points[it], x, y) <= radius * radius }
    }

    /**
     * Starts a drag at ([x], [y]): grabs the point within [radius], or adds one there.
     * Returns null when nothing can be grabbed (a full curve and no point nearby).
     */
    fun startDrag(points: List<BrushCurvePoint>, x: Float, y: Float, radius: Float): CurveDrag? {
        val base = editable(points)
        pointNear(base, x, y, radius)?.let { return CurveDrag(base, it) }
        if (base.size >= MAX_POINTS) return null
        val added = BrushCurvePoint(x.coerceIn(.001f, .999f), y.coerceIn(0f, 1f))
        val next = (base + added).sortedBy { it.x }
        return CurveDrag(next, next.indexOf(added))
    }

    /** [points] with the point at [index] removed; the end points always stay. */
    fun remove(points: List<BrushCurvePoint>, index: Int): List<BrushCurvePoint> =
        if (index <= 0 || index >= points.lastIndex) points else points.filterIndexed { i, _ -> i != index }

    /** [points] with the point at [index] moved to ([x], [y]) within its neighbours. */
    fun move(points: List<BrushCurvePoint>, index: Int, x: Float, y: Float): List<BrushCurvePoint> {
        if (index !in points.indices) return points
        val movedX = when (index) {
            0 -> 0f
            points.lastIndex -> 1f
            // Imported curves can hold unsorted points; never pass coerceIn an inverted range.
            else -> x.coerceIn(minOf(points[index - 1].x, points[index + 1].x), maxOf(points[index - 1].x, points[index + 1].x))
        }
        return points.mapIndexed { i, point -> if (i == index) BrushCurvePoint(movedX, y.coerceIn(0f, 1f)) else point }
    }

    private fun distanceSquared(point: BrushCurvePoint, x: Float, y: Float): Float =
        (point.x - x) * (point.x - x) + (point.y - y) * (point.y - y)
}

/** One drag on the graph: [base] is the curve when the finger went down, [index] the point it holds. */
data class CurveDrag(val base: List<BrushCurvePoint>, val index: Int) {
    /** Whether the held point can be dragged off the graph to remove it. */
    val removable: Boolean get() = index in 1 until base.lastIndex

    /** The curve with the held point at ([x], [y]); dragged well off the graph, an inner point is removed. */
    fun at(x: Float, y: Float): List<BrushCurvePoint> {
        val margin = PressureCurveEditing.REMOVE_MARGIN
        val outside = x < -margin || x > 1f + margin || y < -margin || y > 1f + margin
        return if (outside && removable) PressureCurveEditing.remove(base, index)
        else PressureCurveEditing.move(base, index, x, y)
    }
}
