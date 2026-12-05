package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.view.ViewConfiguration
import app.inkloom.document.ViewportTransform
import kotlin.math.hypot

/**
 * CSP's Select area by dragging for page objects, on a layer that has no vector lines: a drag from an
 * empty spot draws a rectangle and selects the objects it touches; a tap reports an empty area, which
 * clears the selection in New selection. Positions are fractions of the page view.
 */
internal class ObjectAreaDrag {
    /** Told the rectangle (left, top, right, bottom; null for a tap) and whether the add-to-pick modifier was held. */
    var onArea: ((FloatArray?, Boolean) -> Unit)? = null
    private var start: Pair<Float, Float>? = null
    private var end = 0f to 0f
    private var adding = false
    private var slop = 0f

    val active: Boolean get() = start != null
    private val moved get() = start?.let { (x, y) -> hypot(end.first - x, end.second - y) > slop } == true

    /** Starts a contact at ([x], [y]) on [view] when the app listens and Select area by dragging is on. */
    fun begin(view: InkCanvasView, x: Float, y: Float, adding: Boolean): Boolean {
        if (onArea == null || !ActiveCanvasPreferences.value.objectTool.areaDrag) return false
        start = x to y; end = x to y; this.adding = adding
        slop = ViewConfiguration.get(view.context).scaledTouchSlop / (view.width.coerceAtLeast(1) * view.viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE))
        return true
    }

    fun move(x: Float, y: Float) { if (start != null) end = x to y }

    /** Ends the contact; true when it was a drag (the tap's own handling stays with the caller). */
    fun finish(x: Float, y: Float): Boolean {
        val (sx, sy) = start ?: return false
        end = x to y
        val drag = moved
        start = null
        onArea?.invoke(if (drag) floatArrayOf(sx, sy, x, y) else null, adding)
        return drag
    }

    fun cancel() { start = null }

    fun draw(canvas: Canvas, view: InkCanvasView) {
        val (sx, sy) = start?.takeIf { moved } ?: return
        val width = view.width; val height = view.height
        paint.strokeWidth = 1.2f * view.resources.displayMetrics.density / view.viewportScale.coerceAtLeast(ViewportTransform.MINIMUM_SCALE)
        canvas.drawRect(minOf(sx, end.first) * width, minOf(sy, end.second) * height, maxOf(sx, end.first) * width, maxOf(sy, end.second) * height, paint)
    }

    private companion object {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2F80ED.toInt(); style = Paint.Style.STROKE }
    }
}
