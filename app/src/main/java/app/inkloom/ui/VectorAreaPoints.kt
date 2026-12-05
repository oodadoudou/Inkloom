package app.inkloom.ui

import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorGesturePath
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorLineShape
import app.inkloom.document.VectorLinePick

/**
 * CSP's Select area by dragging with Control point as its target: the control points a rectangle
 * holds, kept as frame pixel positions keyed "x:y" so the Selection mode can add and remove them,
 * and moved together by a drag from one of them.
 */
internal object VectorAreaPoints {
    /** How near, in frame pixels, a kept position must be to the control point it stands for. */
    private const val REACH = .5f

    private fun key(x: Float, y: Float) = "$x:$y"

    fun positions(keys: Set<String>): List<Pair<Float, Float>> = keys.mapNotNull { k ->
        val x = k.substringBefore(':').toFloatOrNull(); val y = k.substringAfter(':').toFloatOrNull()
        if (x == null || y == null) null else x to y
    }

    private fun controlPoints(content: VectorLayerContent, frame: VectorFrame) = content.strokes.flatMap { stroke ->
        VectorLineShape.controlPoints(stroke, frame).map { Triple(stroke.id, frame.pixelX(stroke.x(it)), frame.pixelY(stroke.y(it))) }
    }

    /** The control points inside the rectangle from ([x0], [y0]) to ([x1], [y1]). */
    fun inRectangle(content: VectorLayerContent, frame: VectorFrame, x0: Float, y0: Float, x1: Float, y1: Float): Set<String> {
        val xs = minOf(x0, x1)..maxOf(x0, x1); val ys = minOf(y0, y1)..maxOf(y0, y1)
        return controlPoints(content, frame).filter { (_, x, y) -> x in xs && y in ys }.mapTo(linkedSetOf()) { (_, x, y) -> key(x, y) }
    }

    /** The lines holding the points [keys]. */
    fun lines(content: VectorLayerContent, frame: VectorFrame, keys: Set<String>): Set<String> =
        controlPoints(content, frame).filter { (_, x, y) -> key(x, y) in keys }.mapTo(linkedSetOf()) { it.first }

    /** [content] with every control point at [points] on lines [ids] moved by ([dx], [dy]). */
    fun moved(content: VectorLayerContent, frame: VectorFrame, ids: Set<String>, points: List<Pair<Float, Float>>, dx: Float, dy: Float): VectorLayerContent =
        points.fold(content) { current, (x, y) -> VectorLinePick.movedPoint(current, frame, ids, VectorGesturePath(listOf(x, y, 1f, x + dx, y + dy, 1f)), REACH) }

    fun shifted(keys: Set<String>, dx: Float, dy: Float): Set<String> = positions(keys).mapTo(linkedSetOf()) { (x, y) -> key(x + dx, y + dy) }
}
