package app.inkloom.document

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The new canvas's place on the old one, in the old one's pixels; its top left may lie outside. */
data class CanvasFrame(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    /** The change that makes this the canvas; what is drawn keeps its size. */
    fun request(dpi: Float) = CanvasSizeRequest(width.toFloat(), height.toFloat(), dpi, offset = -left.toFloat() to -top.toFloat())
}

/** What of a [CanvasFrame] is dragged: -1 the left or top side, 1 the right or bottom one, 0 neither; both 0 is the whole frame. */
data class CanvasFrameHandle(val x: Int, val y: Int) {
    companion object {
        val INSIDE = CanvasFrameHandle(0, 0)
        val SIDES = listOf(-1, 0, 1).flatMap { y -> listOf(-1, 0, 1).map { x -> CanvasFrameHandle(x, y) } }.filter { it != INSIDE }
    }
}

/** Changing a [CanvasFrame] by hand or by number, inside the sizes a canvas can have. */
object CanvasFrameEdit {
    /** What a contact at ([x], [y]) takes hold of, a side within [reach]; null outside the frame. */
    fun handleAt(frame: CanvasFrame, x: Float, y: Float, reach: Float): CanvasFrameHandle? {
        // Between two near sides there stays room to take the whole frame.
        fun side(value: Float, low: Int, high: Int): Int? {
            val inner = min(reach, (high - low) / 3f)
            return when {
                value < low - reach || value > high + reach -> null
                value <= low + inner -> -1
                value >= high - inner -> 1
                else -> 0
            }
        }
        return CanvasFrameHandle(side(x, frame.left, frame.right) ?: return null, side(y, frame.top, frame.bottom) ?: return null)
    }

    /**
     * [start] with [handle] dragged by ([dx], [dy]). [keepRatio] keeps its proportions, [fromCenter] moves the opposite
     * side too. A dragged side within [reach] of a side of the [pageWidth] x [pageHeight] page goes on to it.
     */
    fun dragged(start: CanvasFrame, handle: CanvasFrameHandle, dx: Float, dy: Float, keepRatio: Boolean, fromCenter: Boolean,
                pageWidth: Int, pageHeight: Int, reach: Float): CanvasFrame {
        fun near(value: Float, vararg sides: Int): Float = sides.map { it - value }.minBy { abs(it) }.takeIf { abs(it) <= reach } ?: 0f
        if (handle == CanvasFrameHandle.INSIDE) {
            fun shift(by: Float, low: Int, high: Int, page: Int): Int {
                val pulls = listOf(near(low + by, 0), near(high + by, page)).filter { it != 0f }
                return (by + (pulls.minByOrNull { abs(it) } ?: 0f)).roundToInt()
            }
            val x = shift(dx, start.left, start.right, pageWidth); val y = shift(dy, start.top, start.bottom, pageHeight)
            return CanvasFrame(start.left + x, start.top + y, start.right + x, start.bottom + y)
        }
        fun grown(side: Int, by: Float, low: Int, high: Int, page: Int): Float {
            if (side == 0) return (high - low).toFloat()
            val moved = by + near((if (side < 0) low else high) + by, 0, page)
            return (high - low) + side * moved * (if (fromCenter) 2 else 1)
        }
        val w = start.width.toFloat(); val h = start.height.toFloat()
        var width = grown(handle.x, dx, start.left, start.right, pageWidth)
        var height = grown(handle.y, dy, start.top, start.bottom, pageHeight)
        if (keepRatio) {
            // A corner follows the pointer along the frame's diagonal.
            val scale = when {
                handle.x == 0 -> height / h
                handle.y == 0 -> width / w
                else -> ((width * w + height * h) / (w * w + h * h))
            }.coerceIn(max(MIN_SIDE / w, MIN_SIDE / h), min(min(MAX_SIDE / w, MAX_SIDE / h), sqrt(MAX_PIXELS / (w * h))).coerceAtLeast(max(MIN_SIDE / w, MIN_SIDE / h)))
            width = w * scale; height = h * scale
        }
        val (fitWidth, fitHeight) = fitted(width, height, handle)
        fun placed(side: Int, low: Int, high: Int, length: Int): Pair<Int, Int> = when {
            fromCenter || side == 0 -> ((low + high - length) / 2f).roundToInt().let { it to it + length }
            side < 0 -> high - length to high
            else -> low to low + length
        }
        val (left, right) = placed(handle.x, start.left, start.right, fitWidth)
        val (top, bottom) = placed(handle.y, start.top, start.bottom, fitHeight)
        return CanvasFrame(left, top, right, bottom)
    }

    /** [frame] at a typed [width] or [height] (one is null), its top left or centre staying. */
    fun sized(frame: CanvasFrame, width: Int?, height: Int?, keepRatio: Boolean, fromCenter: Boolean): CanvasFrame {
        val w = width ?: if (keepRatio && height != null) (frame.width.toFloat() * height / frame.height).roundToInt() else frame.width
        val h = height ?: if (keepRatio && width != null) (frame.height.toFloat() * width / frame.width).roundToInt() else frame.height
        val (fitWidth, fitHeight) = fitted(w.toFloat(), h.toFloat(), CanvasFrameHandle(if (width != null) 1 else 0, if (height != null) 1 else 0))
        val left = if (fromCenter) ((frame.left + frame.right - fitWidth) / 2f).roundToInt() else frame.left
        val top = if (fromCenter) ((frame.top + frame.bottom - fitHeight) / 2f).roundToInt() else frame.top
        return CanvasFrame(left, top, left + fitWidth, top + fitHeight)
    }

    /** A size a canvas can have; when the area is too large, what [handle] changes gives way. */
    private fun fitted(width: Float, height: Float, handle: CanvasFrameHandle): Pair<Int, Int> {
        var w = width.roundToInt().coerceIn(MIN_SIDE, MAX_SIDE); var h = height.roundToInt().coerceIn(MIN_SIDE, MAX_SIDE)
        if (w.toLong() * h > MAX_PIXELS) when {
            handle.y == 0 -> w = (MAX_PIXELS / h).toInt()
            handle.x == 0 -> h = (MAX_PIXELS / w).toInt()
            else -> { val scale = sqrt(MAX_PIXELS.toDouble() / (w.toLong() * h)); w = (w * scale).toInt(); h = (h * scale).toInt() }
        }
        return w to h
    }

    private const val MIN_SIDE = CanvasSizing.MIN_SIDE
    private const val MAX_SIDE = CanvasSizing.MAX_SIDE
    private const val MAX_PIXELS = CanvasSizing.MAX_PIXELS
}
