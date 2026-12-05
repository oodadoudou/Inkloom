package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import app.inkloom.document.ComicFrame
import app.inkloom.document.FrameRotation
import kotlin.math.abs
import kotlin.math.hypot

/**
 * CSP's rotation handle on a frame the Object tool selected: a knob above the frame's bounding box;
 * dragging it turns the frame about the box's centre, in 45° steps with Shift. View pixels throughout.
 */
internal class FrameObjectRotation(private val density: Float) {
    /** The frame the Object tool selected, or null. */
    var frameId: String? = null
    private var fromX = 0f
    private var fromY = 0f
    private var angle = 0f
    var turning = false
        private set

    fun knob(frame: ComicFrame, width: Float, height: Float, scale: Float): Pair<Float, Float> {
        val top = (0 until frame.count).minOf(frame::y) * height
        return FrameRotation.centre(frame).first * width to top - KNOB_OFFSET_DP * density / scale
    }

    fun hits(frames: List<ComicFrame>, x: Float, y: Float, width: Float, height: Float, scale: Float): Boolean {
        val frame = frames.firstOrNull { it.id == frameId } ?: return false
        val (kx, ky) = knob(frame, width, height, scale)
        return hypot(x - kx, y - ky) <= KNOB_REACH_DP * density / scale
    }

    fun begin(frames: List<ComicFrame>, x: Float, y: Float, width: Float, height: Float, scale: Float): Boolean {
        if (!hits(frames, x, y, width, height, scale)) return false
        turning = true; fromX = x; fromY = y; angle = 0f
        return true
    }

    fun drag(frames: List<ComicFrame>, x: Float, y: Float, width: Float, height: Float, shift: Boolean) {
        val frame = frames.firstOrNull { it.id == frameId } ?: return
        val (cx, cy) = FrameRotation.centre(frame)
        angle = FrameRotation.angle(cx * width, cy * height, fromX, fromY, x, y, FrameRotation.SHIFT_STEP.takeIf { shift })
    }

    /** Ends the turn: the rotation to apply, or null when the frame did not turn. */
    fun end(): FrameEditRequest.Rotate? {
        val id = frameId.takeIf { turning && abs(angle) > MIN_TURN }
        turning = false
        return id?.let { FrameEditRequest.Rotate(it, angle) }
    }

    fun cancel() { turning = false }

    /** [frames] as they look while the frame turns. */
    fun shown(frames: List<ComicFrame>, pageWidth: Float, pageHeight: Float): List<ComicFrame> =
        if (!turning) frames else frames.map { if (it.id == frameId) FrameRotation.rotated(it, angle, pageWidth, pageHeight) else it }

    fun draw(canvas: Canvas, frames: List<ComicFrame>, width: Float, height: Float, scale: Float, line: Paint, fill: Paint) {
        val frame = frames.firstOrNull { it.id == frameId } ?: return
        val left = (0 until frame.count).minOf(frame::x) * width; val right = (0 until frame.count).maxOf(frame::x) * width
        val top = (0 until frame.count).minOf(frame::y) * height; val bottom = (0 until frame.count).maxOf(frame::y) * height
        canvas.drawRect(left, top, right, bottom, line)
        val (kx, ky) = knob(frame, width, height, scale)
        canvas.drawLine(kx, top, kx, ky, line)
        val r = KNOB_DP * density / scale
        canvas.drawCircle(kx, ky, r, fill)
        canvas.drawCircle(kx, ky, r, line)
    }

    private companion object {
        const val KNOB_OFFSET_DP = 24f
        const val KNOB_DP = 6f
        const val KNOB_REACH_DP = 16f
        const val MIN_TURN = 1e-4f
    }
}
