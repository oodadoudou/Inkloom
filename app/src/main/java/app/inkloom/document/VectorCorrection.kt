package app.inkloom.document

/**
 * One Correct line gesture on a vector layer, in frame pixels.
 *
 * [brushRadius] is the tool's radius for width, smoothing and simplifying; [reach] is how close
 * the gesture must come to pick a line, point or line end. [amount] is the correction strength
 * from 0 to 1. [penDiameter] and [penMinimumScale] give the width Redraw width paints.
 */
data class VectorCorrectionGesture(
    val path: VectorGesturePath,
    val brushRadius: Float,
    val reach: Float,
    val amount: Float,
    val penDiameter: Float,
    val penMinimumScale: Float,
)

/** Applies each Correct line mode to a vector layer's lines as a pure edit. */
object VectorCorrection {
    /** Largest Simplify tolerance in pixels, at full strength. */
    private const val MAXIMUM_SIMPLIFY_TOLERANCE = 8f

    fun simplifyTolerance(amount: Float) = .5f + amount.coerceIn(0f, 1f) * (MAXIMUM_SIMPLIFY_TOLERANCE - .5f)

    /** The lines after [gesture]; the same content when nothing changes. */
    fun apply(content: VectorLayerContent, frame: VectorFrame, mode: CorrectLineMode, gesture: VectorCorrectionGesture): VectorLayerContent {
        val path = gesture.path
        val reach = maxOf(gesture.brushRadius, gesture.reach)
        val edited = when (mode) {
            CorrectLineMode.CONTROL_POINTS -> return VectorLineShape.moveControlPoint(content, frame, path, gesture.reach)
            CorrectLineMode.CONNECT -> return VectorLineJoin.connect(content, frame, path, reach)
            CorrectLineMode.REDRAW_LINE -> return VectorLineJoin.redraw(content, frame, path, gesture.reach)
            CorrectLineMode.SMOOTH -> content.strokes.map { VectorLineShape.smooth(it, frame, path, reach, gesture.amount) }
            CorrectLineMode.SIMPLIFY -> content.strokes.map {
                VectorLineShape.simplify(it, frame, path, reach, simplifyTolerance(gesture.amount))
            }
            CorrectLineMode.ADJUST_WIDTH -> content.strokes.map {
                VectorLineWidthEdit.adjust(it, frame, path, reach, VectorLineWidthEdit.factor(gesture.amount))
            }
            CorrectLineMode.REDRAW_WIDTH -> content.strokes.map {
                VectorLineWidthEdit.redraw(it, frame, path, reach, gesture.penDiameter, gesture.penMinimumScale)
            }
        }
        return if (edited.indices.all { edited[it] === content.strokes[it] }) content else content.copy(strokes = edited)
    }
}
