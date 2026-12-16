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
    /** The drawing colour Change colour gives the lines. */
    val penColorArgb: Int = 0xFF000000.toInt(),
)

/** Applies each Correct line mode to a vector layer's lines as a pure edit. */
object VectorCorrection {
    /** Largest Simplify tolerance in pixels, at full strength. */
    private const val MAXIMUM_SIMPLIFY_TOLERANCE = 8f

    /** Connect vector line's level from the strength: 1..100 pixels. */
    fun connectGap(amount: Float) = 1f + amount.coerceIn(0f, 1f) * 99f

    fun simplifyTolerance(amount: Float) = .5f + amount.coerceIn(0f, 1f) * (MAXIMUM_SIMPLIFY_TOLERANCE - .5f)

    /** The lines after [gesture]; the same content when nothing changes. */
    fun apply(content: VectorLayerContent, frame: VectorFrame, mode: CorrectLineMode, gesture: VectorCorrectionGesture): VectorLayerContent {
        val path = gesture.path
        val reach = maxOf(gesture.brushRadius, gesture.reach)
        val edited = when (mode) {
            CorrectLineMode.CONTROL_POINTS -> return controlPoint(content, frame, gesture)
            // Remove dust works on raster layers only.
            CorrectLineMode.REMOVE_DUST, CorrectLineMode.SELECT_DUST -> return content
            CorrectLineMode.PINCH -> return gesture.options.let { o ->
                VectorLineShape.pinch(content, frame, path, gesture.reach, gesture.amount,
                    VectorLineShape.PinchSettings(o.pinchArea, o.pinchEnds, o.pinchPressure, o.pinchAddPoints, o.pinchConnect))
            }
            // Connection level: ends at most the level (1..100, from the strength) in pixels apart are joined.
            CorrectLineMode.CONNECT -> return VectorLineJoin.connect(content, frame, path, reach,
                maxGap = connectGap(gesture.amount), different = gesture.options.connectDifferent)
            CorrectLineMode.REDRAW_LINE -> return redrawLine(content, frame, path, gesture.reach, gesture.options)
            CorrectLineMode.PRESSURE -> return VectorLineTools.pressure(content, frame, path, gesture.reach)
            CorrectLineMode.CHANGE_WIDTH -> return VectorLineTools.changeWidth(content, frame, path, reach, gesture.penDiameter)
            CorrectLineMode.CHANGE_COLOR -> return VectorLineTools.changeColor(content, frame, path, reach, gesture.penColorArgb)
            CorrectLineMode.SMOOTH -> content.strokes.map { VectorLineShape.smooth(it, frame, path, reach, gesture.amount) }
            CorrectLineMode.SIMPLIFY -> content.strokes.mapNotNull {
                val o = gesture.options
                val shortLength = o.deleteShortLength
                // Simplify whole line: a line the gesture touches is simplified end to end.
                val whole = o.simplifyWholeLine && path.touches(PixelLine(it, frame), reach)
                if (o.simplifyDeleteShort && VectorLineShape.shortUnder(it, frame, path, reach, shortLength)) null
                else VectorLineShape.simplify(it, frame, path, if (whole) Float.MAX_VALUE else reach, simplifyTolerance(gesture.amount),
                    o.simplifySmoothCorner, o.simplifyConvertCurve)
            }
            CorrectLineMode.ADJUST_WIDTH -> gesture.options.let { o ->
                // Values are in pixels; frame pixels are the layer's pixels.
                val px = 1f
                val values = VectorLineWidthEdit.WidthValues(o.widthAdd * px, o.widthSubtract * px, o.widthMultiply, o.widthDivide, o.widthConstant * px, o.widthAddPoints)
                content.strokes.map { VectorLineWidthEdit.process(it, frame, path, reach, o.widthProcess, gesture.amount, gesture.penDiameter, o.wholeLine, values) }
            }
            CorrectLineMode.REDRAW_WIDTH -> content.strokes.map {
                VectorLineWidthEdit.redraw(it, frame, path, reach, gesture.penDiameter, gesture.penMinimumScale)
            }
        }
        return if (edited.size == content.strokes.size && edited.indices.all { edited[it] === content.strokes[it] }) content else content.copy(strokes = edited)
    }

    /** Redraw vector line with Fix end, then its Connect lines (ends the redraw left touching) and Simplify. */
    private fun redrawLine(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float,
                           o: app.inkloom.settings.VectorEditOptions): VectorLayerContent {
        var edited = VectorLineJoin.redraw(content, frame, path, reach, o.redrawEnds)
        if (edited === content) return content
        val changed = edited.strokes.indices.firstOrNull { it >= content.strokes.size || edited.strokes[it] !== content.strokes[it] }
        if (o.redrawSimplify && changed != null) {
            val tolerance = simplifyTolerance(o.redrawSimplifyLevel / 100f)
            edited = edited.copy(strokes = edited.strokes.mapIndexed { i, it -> if (i == changed) VectorLineShape.simplify(it, frame, path, reach, tolerance) else it })
        }
        if (o.redrawConnect) edited = VectorLineJoin.connect(edited, frame, path, reach, maxGap = reach, different = false)
        return edited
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
