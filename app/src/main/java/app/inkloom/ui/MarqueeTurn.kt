package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import app.inkloom.document.FigureGeometry
import app.inkloom.document.StrokePoint
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.figureInput
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * CSP's Adjust angle after fixed for the selection marquee and the dust area: after the drag the outline
 * waits; drags turn it about its centre (in steps of Snap angle), and a tap fixes it.
 * Outlines are page fractions of a page of [pageWidth] × [pageHeight] pixels.
 */
internal class MarqueeTurn {
    private var outline: List<StrokePoint>? = null
    private var fixed: ((List<StrokePoint>) -> Unit)? = null
    private var tool = FigureInputTool.SELECTION_MARQUEE
    private var pageWidth = 1f
    private var pageHeight = 1f
    private var angle = 0f
    private var base = 0f
    private var start = 0f
    private var downX = 0f
    private var downY = 0f
    private var travelled = false

    val active: Boolean get() = outline != null

    /** Holds [shape] for turning when [tool]'s Adjust angle is on; false (nothing held) otherwise. */
    fun hold(tool: FigureInputTool, shape: List<StrokePoint>, pageWidth: Float, pageHeight: Float, onFixed: (List<StrokePoint>) -> Unit): Boolean {
        if (!ActiveCanvasPreferences.value.figureInput(tool).adjustAngle || shape.size < 3) return false
        this.tool = tool; outline = shape; fixed = onFixed
        this.pageWidth = pageWidth.coerceAtLeast(1f); this.pageHeight = pageHeight.coerceAtLeast(1f)
        angle = 0f
        return true
    }

    fun clear() { outline = null; fixed = null; angle = 0f }

    private fun center(shape: List<StrokePoint>): Pair<Float, Float> =
        (shape.minOf { it.x } + shape.maxOf { it.x }) / 2f * pageWidth to (shape.minOf { it.y } + shape.maxOf { it.y }) / 2f * pageHeight

    /** The held outline turned by the angle so far. */
    fun turned(): List<StrokePoint> {
        val shape = outline ?: return emptyList()
        if (angle == 0f) return shape
        val (cx, cy) = center(shape)
        val c = cos(angle); val s = sin(angle)
        return shape.map { p ->
            val x = p.x * pageWidth - cx; val y = p.y * pageHeight - cy
            StrokePoint((cx + x * c - y * s) / pageWidth, (cy + x * s + y * c) / pageHeight)
        }
    }

    /** A contact at page fraction ([x], [y]) while the tool that made the outline is [held] (else it is dropped); [slop] is how far, as a page fraction, a tap may move. True when it was taken. */
    fun touch(event: MotionEvent, held: Boolean, x: Float, y: Float, slop: Float): Boolean {
        if (!held) { clear(); return false }
        val shape = outline ?: return false
        val (cx, cy) = center(shape)
        val px = x * pageWidth; val py = y * pageHeight
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = x; downY = y; travelled = false; start = atan2(py - cy, px - cx); base = angle }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(x - downX, y - downY) > slop) travelled = true
                if (travelled && hypot(px - cx, py - cy) >= 1f)
                    angle = FigureGeometry.snapAngle(base + atan2(py - cy, px - cx) - start, ActiveCanvasPreferences.value.figureInput(tool).snapAngleDegrees)
            }
            MotionEvent.ACTION_UP -> if (!travelled) { val done = fixed; val result = turned(); clear(); done?.invoke(result) }
            MotionEvent.ACTION_CANCEL -> travelled = false
        }
        return true
    }

    /** The held outline, turned, over a page drawn [width] × [height]; dropped once its tool is no longer [held]. */
    fun draw(canvas: Canvas, held: Boolean, width: Int, height: Int, paint: Paint) {
        if (!held) { clear(); return }
        val shape = turned().takeIf { it.size >= 3 } ?: return
        val path = Path().apply {
            moveTo(shape[0].x * width, shape[0].y * height)
            for (i in 1 until shape.size) lineTo(shape[i].x * width, shape[i].y * height)
            close()
        }
        canvas.drawPath(path, paint)
    }

    companion object {
        /** A dust area box (left, top, right, bottom page fractions) as its four corners. */
        fun corners(box: android.graphics.RectF): List<StrokePoint> =
            listOf(StrokePoint(box.left, box.top), StrokePoint(box.right, box.top), StrokePoint(box.right, box.bottom), StrokePoint(box.left, box.bottom))
    }
}
