package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.inkloom.document.ObjectSnap
import app.inkloom.document.SnapBox
import app.inkloom.document.SnapResult
import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.engine.v5.tools.SelectionTransformNode
import app.inkloom.engine.v5.tools.SelectionTransformPose
import app.inkloom.settings.MoveSnapPreferences
import kotlin.math.abs
import kotlin.math.round

/** The lines a moved layer or a transformed picture snaps to, in its own pixels. */
internal class SnapLines(val xs: List<Float>, val ys: List<Float>) {
    val isEmpty: Boolean get() = xs.isEmpty() && ys.isEmpty()

    companion object {
        /** The lines [snap] and View > Snap ask for on a [width] x [height] canvas; [layers] is read only when they count. */
        fun of(width: Int, height: Int, snap: MoveSnapPreferences, canvasHasEdges: Boolean = true, layers: () -> List<SnapBox>): SnapLines {
            val view = ActiveViewSnap.value
            val xs = mutableListOf<Float>(); val ys = mutableListOf<Float>()
            if (snap.canvas && view.objectsSnapToBorders && canvasHasEdges) {
                xs += listOf(0f, width / 2f, width.toFloat()); ys += listOf(0f, height / 2f, height.toFloat())
                ActiveViewSnap.borderXs.mapTo(xs) { it * width }; ActiveViewSnap.borderYs.mapTo(ys) { it * height }
            }
            if (snap.layers && view.snapBetweenObjects) layers().forEach { box ->
                xs += listOf(box.left, box.centerX, box.right); ys += listOf(box.top, box.centerY, box.bottom)
            }
            return SnapLines(xs, ys)
        }
    }
}

/** Snaps the move of a layer, whose drawn part is [box], to [lines]; positions are whole layer pixels. */
internal class LayerMoveSnap(private val box: SnapBox, private val lines: SnapLines) {
    /** [offset] moved on to the lines within [threshold], and those lines. With [fixDirection] only the way it goes snaps. */
    fun snap(offset: Pair<Int, Int>, threshold: Float, fixDirection: Boolean): Pair<Pair<Int, Int>, SnapResult> {
        val (dx, dy) = offset
        val near = ObjectSnap.snapToLines(box.moved(dx.toFloat(), dy.toFloat()),
            if (fixDirection && dx == 0) emptyList() else lines.xs, if (fixDirection && dy == 0) emptyList() else lines.ys, threshold)
        return (round(dx + near.dx).toInt() to round(dy + near.dy).toInt()) to near
    }
}

/** The box round everything [this] pose shows. */
internal fun SelectionTransformPose.shownBox(): SnapBox {
    val points = mesh ?: sourceCorners()
    return SnapBox(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second })
}

/** A picture moved to [next]: its edges and centre go to the nearest of [lines], an upright one's edges on whole pixels. */
internal fun snapMovedPose(next: SelectionTransformPose, lines: SnapLines, threshold: Float): Pair<SelectionTransformPose, SnapResult> {
    val box = next.shownBox()
    val near = ObjectSnap.snapToLines(box, lines.xs, lines.ys, threshold)
    val upright = next.angle.mod(90f) == 0f
    fun shift(edge: Float, by: Float, snapped: Boolean) = if (snapped && upright) round(edge + by) - edge else by
    val dx = shift(box.left, near.dx, near.guideX != null); val dy = shift(box.top, near.dy, near.guideY != null)
    return next.withPose(next.copy(centerX = next.centerX + dx, centerY = next.centerY + dy)) to near
}

/**
 * A picture scaled by dragging [node] to [next]: the dragged sides go to the nearest of [lines] while the
 * opposite ones stay. A turned picture has no upright sides and does not snap. With one scale for both ways
 * ([SelectionTransformMode.UNIFORM]) the nearer line decides.
 */
internal fun snapScaledPose(next: SelectionTransformPose, node: SelectionTransformNode, mode: SelectionTransformMode,
                            lines: SnapLines, threshold: Float): Pair<SelectionTransformPose, SnapResult> {
    if (next.angle != 0f || node == SelectionTransformNode.MOVE || node == SelectionTransformNode.ROTATE) return next to SnapResult()
    val sideX = (node.x - .5f) * 2f; val sideY = (node.y - .5f) * 2f
    val anchor = next.point(1f - node.x, 1f - node.y)
    // A line on the far side of the fixed edge would turn the picture over.
    fun line(side: Float, from: Float, length: Float, targets: List<Float>): Pair<Float, Float>? =
        if (side == 0f) null else ObjectSnap.nearest(listOf(from + side * length), targets.filter { (it - from) * side >= 1f }, threshold)
    var x = line(sideX, anchor.first, next.width, lines.xs)
    var y = line(sideY, anchor.second, next.height, lines.ys)
    var width = next.width; var height = next.height
    if (mode == SelectionTransformMode.UNIFORM) {
        if (x != null && y != null) if (abs(x.first) <= abs(y.first)) y = null else x = null
        val scale = x?.let { abs(it.second - anchor.first) / next.width } ?: y?.let { abs(it.second - anchor.second) / next.height } ?: 1f
        width *= scale; height *= scale
    } else {
        x?.let { width = abs(it.second - anchor.first) }
        y?.let { height = abs(it.second - anchor.second) }
    }
    if (x == null && y == null) return next to SnapResult()
    val pose = next.withPose(next.copy(centerX = anchor.first + sideX * width / 2f, centerY = anchor.second + sideY * height / 2f, width = width, height = height))
    return pose to SnapResult(x?.first ?: 0f, y?.first ?: 0f, x?.second, y?.second)
}

/** The lines just snapped to, right across a [viewWidth] x [viewHeight] canvas showing [width] x [height] pixels. */
internal fun drawSnapGuides(canvas: Canvas, snapped: SnapResult, width: Int, height: Int, viewWidth: Int, viewHeight: Int, strokeWidth: Float) {
    if (!ActiveViewSnap.value.showSnapGuides || width <= 0 || height <= 0) return
    if (snapped.guideX == null && snapped.guideY == null) return
    guidePaint.strokeWidth = strokeWidth
    // A line on the very edge would show only half.
    val inside = strokeWidth / 2f
    snapped.guideX?.let { val x = (it * viewWidth / width).coerceIn(inside, viewWidth - inside); canvas.drawLine(x, 0f, x, viewHeight.toFloat(), guidePaint) }
    snapped.guideY?.let { val y = (it * viewHeight / height).coerceIn(inside, viewHeight - inside); canvas.drawLine(0f, y, viewWidth.toFloat(), y, guidePaint) }
}

private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(238, 170, 30); style = Paint.Style.STROKE }
