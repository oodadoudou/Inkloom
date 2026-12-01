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
    val options: app.inkloom.settings.VectorEditOptions = app.inkloom.settings.VectorEditOptions(),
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
            CorrectLineMode.CONTROL_POINTS -> return controlPoint(content, frame, gesture)
            // Remove dust works on raster layers only.
            CorrectLineMode.REMOVE_DUST, CorrectLineMode.SELECT_DUST -> return content
            CorrectLineMode.PINCH -> return VectorLineShape.pinch(content, frame, path, gesture.reach, gesture.amount,
                gesture.options.pinchRange, gesture.options.pinchFixEnd)
            CorrectLineMode.CONNECT -> return VectorLineJoin.connect(content, frame, path, reach)
            CorrectLineMode.REDRAW_LINE -> return VectorLineJoin.redraw(content, frame, path, gesture.reach)
            CorrectLineMode.SMOOTH -> content.strokes.map { VectorLineShape.smooth(it, frame, path, reach, gesture.amount) }
            CorrectLineMode.SIMPLIFY -> content.strokes.mapNotNull {
                if (gesture.options.simplifyDeleteShort && VectorLineShape.shortUnder(it, frame, path, reach, gesture.brushRadius * 2f)) null
                else VectorLineShape.simplify(it, frame, path, reach, simplifyTolerance(gesture.amount),
                    gesture.options.simplifySmoothCorner, gesture.options.simplifyConvertCurve)
            }
            CorrectLineMode.ADJUST_WIDTH -> content.strokes.map {
                VectorLineWidthEdit.process(it, frame, path, reach, gesture.options.widthProcess, gesture.amount, gesture.penDiameter, gesture.options.wholeLine)
            }
            CorrectLineMode.REDRAW_WIDTH -> content.strokes.map {
                VectorLineWidthEdit.redraw(it, frame, path, reach, gesture.penDiameter, gesture.penMinimumScale)
            }
        }
        return if (edited.size == content.strokes.size && edited.indices.all { edited[it] === content.strokes[it] }) content else content.copy(strokes = edited)
    }

    /** Control point: the touch's operation (Move drags; the others act where the touch starts). */
    private fun controlPoint(content: VectorLayerContent, frame: VectorFrame, gesture: VectorCorrectionGesture): VectorLayerContent {
        val path = gesture.path
        val x = path.x(0); val y = path.y(0)
        return when (gesture.options.controlPoint) {
            app.inkloom.settings.ControlPointOperation.MOVE -> VectorLineShape.moveControlPoint(content, frame, path, gesture.reach)
            app.inkloom.settings.ControlPointOperation.ADD -> VectorControlPoints.add(content, frame, x, y, gesture.reach)
            app.inkloom.settings.ControlPointOperation.DELETE -> VectorControlPoints.delete(content, frame, x, y, gesture.reach)
            app.inkloom.settings.ControlPointOperation.SWITCH_CORNER -> VectorControlPoints.switchCorner(content, frame, x, y, gesture.reach)
            app.inkloom.settings.ControlPointOperation.WIDTH -> VectorControlPoints.width(content, frame, path, gesture.reach)
            app.inkloom.settings.ControlPointOperation.OPACITY -> VectorControlPoints.opacity(content, frame, path, gesture.reach)
            app.inkloom.settings.ControlPointOperation.SPLIT -> VectorControlPoints.split(content, frame, x, y, gesture.reach)
        }
    }
}
