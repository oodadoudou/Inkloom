package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import app.inkloom.document.FigureGeometry
import app.inkloom.settings.BalloonTool
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * CSP's Adjust angle after fixed for the box balloons: after the drag the balloon waits, drags turn
 * it about its centre, and a tap fixes it. The box is in view pixels.
 */
internal class BalloonBoxTurn {
    var box: FloatArray? = null
        private set
    var angle = 0f
        private set
    private var base = 0f
    private var start = 0f

    val active: Boolean get() = box != null
    val degrees: Float get() = Math.toDegrees(angle.toDouble()).toFloat()

    fun begin(box: FloatArray) { this.box = box; angle = 0f }
    fun clear() { box = null; angle = 0f }

    private fun center(): Pair<Float, Float> = box?.let { (it[0] + it[2]) / 2f to (it[1] + it[3]) / 2f } ?: (0f to 0f)

    fun press(x: Float, y: Float) {
        val (cx, cy) = center()
        start = atan2(y - cy, x - cx); base = angle
    }

    fun drag(x: Float, y: Float, stepDegrees: Float) {
        val (cx, cy) = center()
        if (hypot(x - cx, y - cy) < 1f) return
        angle = FigureGeometry.snapAngle(base + atan2(y - cy, x - cx) - start, stepDegrees)
    }

    companion object {
        /** The balloon [tool] would make of view box [b], turned by [degrees], as a dashed outline. */
        fun drawBox(canvas: Canvas, b: FloatArray, tool: BalloonTool?, corner: Float?, degrees: Float, paint: Paint) {
            val left = min(b[0], b[2]); val top = min(b[1], b[3]); val right = max(b[0], b[2]); val bottom = max(b[1], b[3])
            canvas.save()
            canvas.rotate(degrees, (left + right) / 2f, (top + bottom) / 2f)
            if (tool == BalloonTool.ELLIPSE) canvas.drawOval(left, top, right, bottom, paint)
            else {
                val radius = (corner ?: 0f) * min(right - left, bottom - top) / 2f
                canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
            }
            canvas.restore()
        }
    }
}
