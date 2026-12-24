package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.view.ViewConfiguration
import app.inkloom.settings.ViewToolExtras
import kotlin.math.abs

/**
 * The Zoom tool's Zoom in on dragged area (a box is dragged, then fills the view) and the Rotate tool's
 * Reset with double-click, for the canvas's navigation contacts. Coordinates are the view's.
 */
internal class ViewToolGestures {
    private var area: FloatArray? = null
    private var lastRotateTap = 0L

    private val extras: ViewToolExtras get() = ActiveCanvasPreferences.value.viewTools

    /** A Zoom tool drag from ([downX], [downY]) to ([x], [y]); true when it draws a box instead of zooming. */
    fun areaMove(downX: Float, downY: Float, x: Float, y: Float): Boolean {
        if (!extras.zoomDragArea || extras.zoomOut) { area = null; return false }
        area = floatArrayOf(downX, downY, x, y)
        return true
    }

    /**
     * The zoom for the box dragged in a view [width] × [height], or null when there is none: the pan
     * that brings its centre to the view's centre, then the factor that fits it, about that centre.
     */
    fun areaFinish(width: Int, height: Int, minSide: Float): Triple<Float, Float, Float>? {
        val box = area ?: return null
        area = null
        val w = abs(box[2] - box[0]); val h = abs(box[3] - box[1])
        if (w < minSide || h < minSide) return null
        val factor = minOf(width / w, height / h)
        return Triple(width / 2f - (box[0] + box[2]) / 2f, height / 2f - (box[1] + box[3]) / 2f, factor)
    }

    fun cancel() { area = null }

    fun draw(canvas: Canvas, paint: Paint) {
        val box = area ?: return
        canvas.drawRect(minOf(box[0], box[2]), minOf(box[1], box[3]), maxOf(box[0], box[2]), maxOf(box[1], box[3]), paint)
    }

    /** A Rotate tool tap at [time]; true when it is the second of a double tap and Reset with double-click is on. */
    fun rotateTap(time: Long): Boolean {
        if (!extras.rotateDoubleTapReset) return false
        val double = lastRotateTap != 0L && time - lastRotateTap <= ViewConfiguration.getDoubleTapTimeout()
        lastRotateTap = if (double) 0L else time
        return double
    }

    /** Rotate's Snap angle step in degrees, or null when off. */
    fun rotateStep(): Float? = extras.takeIf { it.rotateSnap }?.rotateStep

    /** Where two fingers turning the view find a stop: every so many degrees, or null for none. */
    fun detentStep(): Float? = extras.takeIf { it.rotateStops }?.let { if (it.rotateSnap) it.rotateStep else ViewToolExtras.STOP_STEP }
}
