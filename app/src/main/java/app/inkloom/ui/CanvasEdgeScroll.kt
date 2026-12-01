package app.inkloom.ui

/**
 * CSP's Auto-scroll at edge of canvas set to Drag: a drag that reaches past the canvas's edge
 * scrolls the canvas toward it, faster the further past. [edge] is the band inside the edge that
 * already counts, since on a tablet the pen cannot leave the screen; [maxStep] caps one move.
 */
internal object CanvasEdgeScroll {
    /** How far to pan the canvas (screen pixels) for a drag at [x], [y] in a [width] × [height] view; zero away from the edges. */
    fun step(x: Float, y: Float, width: Float, height: Float, edge: Float, maxStep: Float): Pair<Float, Float> {
        if (width <= 0f || height <= 0f || !x.isFinite() || !y.isFinite()) return 0f to 0f
        fun axis(position: Float, size: Float): Float = when {
            position < edge -> ((edge - position) / edge * maxStep).coerceAtMost(maxStep)
            position > size - edge -> -((position - (size - edge)) / edge * maxStep).coerceAtMost(maxStep)
            else -> 0f
        }
        return axis(x, width) to axis(y, height)
    }
}
