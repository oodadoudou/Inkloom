package app.inkloom.ui

import android.view.MotionEvent
import app.inkloom.document.LightTableLayer
import app.inkloom.settings.LightTableDrag
import app.inkloom.settings.LightTableToolOptions
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * CSP's Light table tool on the canvas: a light table layer is picked by touching it; a drag moves it
 * or (Drag: Rotate) turns it about its centre, a corner square scales it and the knob above turns it.
 * A tap sets the centre it turns and flips about (Click: Move center), and two fingers move, scale and
 * turn it as Touch allows. The change shows while dragging ([draft]) and is handed over once, when the
 * contact lifts.
 */
internal class LightTableTool {
    private enum class Handle { DRAG, SCALE, ROTATE, CENTER, TWO }

    /** The layer being changed and how it looks now, while a drag lasts. */
    var draft: LightTableImage? = null
        private set
    private var handle = Handle.DRAG
    private var start: LightTableLayer? = null
    private var downX = 0f
    private var downY = 0f
    private var travelled = false
    private var twoStart: FloatArray? = null

    private val options: LightTableToolOptions get() = ActiveCanvasPreferences.value.animation.lightTableTool

    /** Whether two-finger contacts come to the tool (Touch has something on). */
    fun twoFingers(): Boolean = options.twoFingers

    /**
     * Handles one event at page point [x], [y] (on screen, the page [width] × [height]); [handleSize] is
     * a handle's size in those units. Returns whether the tool took the event.
     */
    fun touch(event: MotionEvent, x: Float, y: Float, images: List<LightTableImage>, selected: String?, width: Int, height: Int, pageWidth: Float,
              handleSize: Float, select: (LightTableImage) -> Unit, done: (LightTableImage) -> Unit): Boolean {
        val o = options
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val chosen = images.firstOrNull { it.entry.id == selected }
                val frame = chosen?.let { LightTableOverlay.frame(it, width, height, pageWidth) }
                val picked = when {
                    chosen != null && frame != null && near(frame.point(0f, -frame.halfHeight - handleSize * 3f), x, y, handleSize * 1.5f) -> chosen to Handle.ROTATE
                    chosen != null && frame != null && listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)
                        .any { (sx, sy) -> near(frame.point(sx * frame.halfWidth, sy * frame.halfHeight), x, y, handleSize * 1.5f) } -> chosen to Handle.SCALE
                    chosen != null && frame != null && frame.contains(x, y) -> chosen to Handle.DRAG
                    // Touching another light table layer picks it.
                    else -> images.lastOrNull { LightTableOverlay.frame(it, width, height, pageWidth).contains(x, y) }?.also(select)?.let { it to Handle.DRAG }
                        ?: chosen?.takeIf { o.tapMovesCenter }?.let { it to Handle.CENTER }
                } ?: return false
                draft = picked.first; handle = picked.second; start = picked.first.entry; downX = x; downY = y; travelled = false; twoStart = null
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val image = draft ?: images.firstOrNull { it.entry.id == selected } ?: return false
                if (event.pointerCount != 2 || !o.twoFingers) return draft != null
                if (draft == null) draft = image
                start = requireNotNull(draft).entry; handle = Handle.TWO; travelled = true
                twoStart = floatArrayOf(event.getX(0), event.getY(0), event.getX(1), event.getY(1))
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val image = draft ?: return false
                val origin = requireNotNull(start)
                if (handle == Handle.TWO) {
                    val begun = twoStart ?: return true
                    if (event.pointerCount >= 2) draft = image.with(twoFinger(origin, begun, event, width, height, o))
                    return true
                }
                if (event.pointerCount != 1) return true
                if (!travelled && hypot(x - downX, y - downY) > handleSize / 2f) travelled = true
                if (!travelled) return true
                val frame = LightTableOverlay.frame(image.with(origin), width, height, pageWidth)
                draft = image.with(when (handle) {
                    Handle.DRAG, Handle.CENTER -> if (o.drag == LightTableDrag.ROTATE) origin.turned(turn(origin, frame, x, y, width, height), width.toFloat(), height.toFloat())
                        else origin.copy(x = origin.x + (x - downX) / width, y = origin.y + (y - downY) / height)
                    Handle.SCALE -> {
                        val from = hypot(downX - frame.cx, downY - frame.cy).coerceAtLeast(1f)
                        origin.copy(scale = (origin.scale * hypot(x - frame.cx, y - frame.cy) / from).coerceIn(.05f, 20f))
                    }
                    Handle.ROTATE -> origin.turned(turn(origin, frame, x, y, width, height), width.toFloat(), height.toFloat())
                    Handle.TWO -> origin
                })
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> return draft != null
            MotionEvent.ACTION_UP -> {
                val image = draft ?: return false
                draft = null
                val origin = start
                if (!travelled && o.tapMovesCenter && (handle == Handle.CENTER || handle == Handle.DRAG) && origin != null)
                    done(image.with(origin.copy(pivotX = (x - width / 2f) / width.coerceAtLeast(1), pivotY = (y - height / 2f) / height.coerceAtLeast(1))))
                else if (image.entry != origin) done(image)
                return true
            }
            MotionEvent.ACTION_CANCEL -> { val had = draft != null; draft = null; return had }
        }
        return draft != null
    }

    /** Degrees turned by a drag from the down point to ([x], [y]) about the layer's pivot, or its centre. */
    private fun turn(origin: LightTableLayer, frame: LightTableFrame, x: Float, y: Float, width: Int, height: Int): Float {
        val cx = origin.pivotX?.let { width / 2f + it * width } ?: frame.cx
        val cy = origin.pivotY?.let { height / 2f + it * height } ?: frame.cy
        return Math.toDegrees((atan2(y - cy, x - cx) - atan2(downY - cy, downX - cx)).toDouble()).toFloat()
    }

    private fun near(point: Pair<Float, Float>, x: Float, y: Float, radius: Float) = hypot(point.first - x, point.second - y) <= radius

    companion object {
        /** [origin] after two fingers went from [begun] (x0, y0, x1, y1) to where [event] has them, as [o]'s Touch allows. */
        internal fun twoFinger(origin: LightTableLayer, begun: FloatArray, event: MotionEvent, width: Int, height: Int, o: LightTableToolOptions): LightTableLayer =
            twoFinger(origin, begun, floatArrayOf(event.getX(0), event.getY(0), event.getX(1), event.getY(1)), width, height, o)

        internal fun twoFinger(origin: LightTableLayer, begun: FloatArray, now: FloatArray, width: Int, height: Int, o: LightTableToolOptions): LightTableLayer {
            var next = origin
            if (o.twoFingerMove) next = next.copy(x = next.x + ((now[0] + now[2]) - (begun[0] + begun[2])) / 2f / width.coerceAtLeast(1),
                y = next.y + ((now[1] + now[3]) - (begun[1] + begun[3])) / 2f / height.coerceAtLeast(1))
            if (o.twoFingerScale) {
                val from = hypot(begun[2] - begun[0], begun[3] - begun[1]).coerceAtLeast(1f)
                next = next.copy(scale = (next.scale * hypot(now[2] - now[0], now[3] - now[1]) / from).coerceIn(.05f, 20f))
            }
            if (o.twoFingerRotate) {
                val turned = Math.toDegrees((atan2(now[3] - now[1], now[2] - now[0]) - atan2(begun[3] - begun[1], begun[2] - begun[0])).toDouble()).toFloat()
                next = next.copy(rotation = ((next.rotation + turned + 540f) % 360f) - 180f)
            }
            return next
        }
    }
}
