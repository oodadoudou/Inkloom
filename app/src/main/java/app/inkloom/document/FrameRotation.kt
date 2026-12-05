package app.inkloom.document

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * CSP's frame rotation with the Object tool: a frame turns about the centre of its bounding box.
 * Frames are page fractions; the turn is done in page units so the shape keeps its proportions.
 */
object FrameRotation {
    /** The centre of [frame]'s bounding box, page fractions. */
    fun centre(frame: ComicFrame): Pair<Float, Float> {
        val xs = (0 until frame.count).map(frame::x); val ys = (0 until frame.count).map(frame::y)
        return (xs.min() + xs.max()) / 2f to (ys.min() + ys.max()) / 2f
    }

    /** [frame] turned by [radians] (clockwise on the page) about its centre on a [pageWidth] × [pageHeight] page. */
    fun rotated(frame: ComicFrame, radians: Float, pageWidth: Float, pageHeight: Float): ComicFrame {
        val (cx, cy) = centre(frame)
        val c = cos(radians); val s = sin(radians)
        return frame.copy(points = (0 until frame.count).flatMap { i ->
            val dx = (frame.x(i) - cx) * pageWidth; val dy = (frame.y(i) - cy) * pageHeight
            listOf(cx + (dx * c - dy * s) / pageWidth, cy + (dx * s + dy * c) / pageHeight)
        })
    }

    /**
     * The turn of a drag about ([cx], [cy]) from ([fromX], [fromY]) to ([toX], [toY]), all in one
     * square unit, in steps of [step] radians when given (CSP's Shift: 45°).
     */
    fun angle(cx: Float, cy: Float, fromX: Float, fromY: Float, toX: Float, toY: Float, step: Float? = null): Float {
        val turn = atan2(toY - cy, toX - cx) - atan2(fromY - cy, fromX - cx)
        return if (step == null || step <= 0f) turn else (turn / step).roundToInt() * step
    }

    /** CSP's Shift step while rotating. */
    const val SHIFT_STEP = (Math.PI / 4).toFloat()
}
