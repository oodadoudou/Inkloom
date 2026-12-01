package app.inkloom.ui

import android.view.MotionEvent
import app.inkloom.document.LightTableLayer
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * CSP's Light table tool on the canvas: a light table layer is picked by touching it; inside its frame
 * a drag moves it, a corner square scales it about its centre and the knob above turns it. The change
 * shows while dragging ([draft]) and is handed over once, when the contact lifts.
 */
internal class LightTableTool {
    private enum class Handle { MOVE, SCALE, ROTATE }

    /** The layer being changed and how it looks now, while a drag lasts. */
    var draft: LightTableImage? = null
        private set
    private var handle = Handle.MOVE
    private var start: LightTableLayer? = null
    private var downX = 0f
    private var downY = 0f

    /**
     * Handles one event at page point [x], [y] (on screen, the page [width] × [height]); [handleSize] is
     * a handle's size in those units. Returns whether the tool took the event.
     */
    fun touch(event: MotionEvent, x: Float, y: Float, images: List<LightTableImage>, selected: String?, width: Int, height: Int, pageWidth: Float,
              handleSize: Float, select: (LightTableImage) -> Unit, done: (LightTableImage) -> Unit): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val chosen = images.firstOrNull { it.entry.id == selected }
                val frame = chosen?.let { LightTableOverlay.frame(it, width, height, pageWidth) }
                val picked = when {
                    chosen != null && frame != null && near(frame.point(0f, -frame.halfHeight - handleSize * 3f), x, y, handleSize * 1.5f) -> chosen to Handle.ROTATE
                    chosen != null && frame != null && listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
                        .any { (sx, sy) -> near(frame.point(sx * frame.halfWidth, sy * frame.halfHeight), x, y, handleSize * 1.5f) } -> chosen to Handle.SCALE
                    chosen != null && frame != null && frame.contains(x, y) -> chosen to Handle.MOVE
                    // Touching another light table layer picks it.
                    else -> images.lastOrNull { LightTableOverlay.frame(it, width, height, pageWidth).contains(x, y) }?.also(select)?.let { it to Handle.MOVE }
                } ?: return false
                draft = picked.first; handle = picked.second; start = picked.first.entry; downX = x; downY = y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val image = draft ?: return false
                val origin = requireNotNull(start)
                val frame = LightTableOverlay.frame(image.with(origin), width, height, pageWidth)
                draft = image.with(when (handle) {
                    Handle.MOVE -> origin.copy(x = origin.x + (x - downX) / width, y = origin.y + (y - downY) / height)
                    Handle.SCALE -> {
                        val from = hypot(downX - frame.cx, downY - frame.cy).coerceAtLeast(1f)
                        origin.copy(scale = (origin.scale * hypot(x - frame.cx, y - frame.cy) / from).coerceIn(.05f, 20f))
                    }
                    Handle.ROTATE -> {
                        val turned = Math.toDegrees((atan2(y - frame.cy, x - frame.cx) - atan2(downY - frame.cy, downX - frame.cx)).toDouble()).toFloat()
                        origin.copy(rotation = ((origin.rotation + turned + 540f) % 360f) - 180f)
                    }
                })
                return true
            }
            MotionEvent.ACTION_UP -> {
                val image = draft ?: return false
                draft = null
                if (image.entry != start) done(image)
                return true
            }
            MotionEvent.ACTION_CANCEL -> { val had = draft != null; draft = null; return had }
        }
        return draft != null
    }

    private fun near(point: Pair<Float, Float>, x: Float, y: Float, radius: Float) = hypot(point.first - x, point.second - y) <= radius
}
