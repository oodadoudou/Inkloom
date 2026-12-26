package app.inkloom.document

import kotlin.math.abs

/** An object's box for snapping, in page units. */
data class SnapBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    fun moved(dx: Float, dy: Float) = SnapBox(left + dx, top + dy, right + dx, bottom + dy)
}

/** How far a moved object shifts to snap, and the lines it snapped to (null where it did not). */
data class SnapResult(val dx: Float = 0f, val dy: Float = 0f, val guideX: Float? = null, val guideY: Float? = null)

/**
 * View > Snap for a moved object: its edges and centre snap to the edges and centres of the
 * other objects (Snap between objects) and to the canvas edges and centre (Snap to canvas), each
 * axis to the nearest line within [threshold].
 */
object ObjectSnap {
    fun snap(moving: SnapBox, others: List<SnapBox>, canvas: SnapBox?, threshold: Float): SnapResult {
        val xs = others.flatMap { listOf(it.left, it.centerX, it.right) } + listOfNotNull(canvas?.left, canvas?.centerX, canvas?.right)
        val ys = others.flatMap { listOf(it.top, it.centerY, it.bottom) } + listOfNotNull(canvas?.top, canvas?.centerY, canvas?.bottom)
        return snapToLines(moving, xs, ys, threshold)
    }

    /** [snap] to upright lines at [xs] and level ones at [ys]. */
    fun snapToLines(moving: SnapBox, xs: List<Float>, ys: List<Float>, threshold: Float): SnapResult {
        val x = nearest(listOf(moving.left, moving.centerX, moving.right), xs, threshold)
        val y = nearest(listOf(moving.top, moving.centerY, moving.bottom), ys, threshold)
        return SnapResult(x?.first ?: 0f, y?.first ?: 0f, x?.second, y?.second)
    }

    /** The shift (target − value) of the closest pair within [threshold], with the target. */
    fun nearest(values: List<Float>, targets: List<Float>, threshold: Float): Pair<Float, Float>? =
        values.flatMap { v -> targets.map { t -> (t - v) to t } }.minByOrNull { abs(it.first) }?.takeIf { abs(it.first) <= threshold }
}
