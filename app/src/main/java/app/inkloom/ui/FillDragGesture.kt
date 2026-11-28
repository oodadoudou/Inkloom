package app.inkloom.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dragging the paint bucket, as in Clip Studio Paint: every closed area the pen passes over is
 * filled, and together they are one fill (one stroke, one undo step). A tap fills the one area under
 * it. Points are in the reference bitmap's pixels, [width] by [height].
 */
internal class FillDragGesture(val width: Int, val height: Int) {
    /** The fill's coverage so far, 0..255 per pixel. */
    private val coverage = ByteArray(width * height)
    /** Pixels a fill was already tried from, or that are already filled. */
    private val tried = BooleanArray(width * height)
    private var lastX = -1
    private var lastY = -1
    var left = width
        private set
    var top = height
        private set
    var right = -1
        private set
    var bottom = -1
        private set

    /** Whether the pen has not touched yet. */
    val isFresh: Boolean get() = lastX < 0
    val isEmpty: Boolean get() = right < left

    /**
     * Moves the pen to ([x], [y]) and fills from each untried point passed on the way, [step] pixels
     * apart. [fill] returns a seed's coverage, or null when nothing there can be filled. [mirror]
     * gives each point's copies on a symmetrical ruler's other divisions, filled as well. True when
     * the fill grew.
     */
    fun extend(x: Int, y: Int, step: Int = 2, mirror: (Int, Int) -> List<Pair<Int, Int>> = { _, _ -> emptyList() },
               fill: (Int, Int) -> Coverage?): Boolean {
        val toX = x.coerceIn(0, width - 1)
        val toY = y.coerceIn(0, height - 1)
        val fromX = if (lastX < 0) toX else lastX
        val fromY = if (lastY < 0) toY else lastY
        lastX = toX
        lastY = toY
        val steps = max(1, (max(abs(toX - fromX), abs(toY - fromY)) + step - 1) / step)
        var grew = false
        for (at in (if (fromX == toX && fromY == toY) steps else 1)..steps) {
            val px = (fromX + (toX - fromX) * at.toFloat() / steps).roundToInt()
            val py = (fromY + (toY - fromY) * at.toFloat() / steps).roundToInt()
            for ((sx, sy) in listOf(px to py) + mirror(px, py)) {
                if (sx !in 0 until width || sy !in 0 until height || tried[sy * width + sx]) continue
                val area = fill(sx, sy)
                if (area == null || !add(area)) miss(sx, sy)
                else grew = true
            }
        }
        return grew
    }

    /** A seed's coverage: [alpha] is [areaWidth] by [areaHeight] at ([areaLeft], [areaTop]). */
    class Coverage(val alpha: ByteArray, val areaLeft: Int, val areaTop: Int, val areaWidth: Int, val areaHeight: Int)

    private fun add(area: Coverage): Boolean {
        var any = false
        for (y in 0 until area.areaHeight) {
            val py = area.areaTop + y
            if (py !in 0 until height) continue
            for (x in 0 until area.areaWidth) {
                val px = area.areaLeft + x
                if (px !in 0 until width) continue
                val value = area.alpha[y * area.areaWidth + x].toInt() and 0xff
                if (value == 0) continue
                val index = py * width + px
                if (value > (coverage[index].toInt() and 0xff)) coverage[index] = value.toByte()
                tried[index] = true
                any = true
                if (px < left) left = px; if (px > right) right = px
                if (py < top) top = py; if (py > bottom) bottom = py
            }
        }
        return any
    }

    /** Nothing fills here (a line): the pixels around it are not tried again. */
    private fun miss(x: Int, y: Int) {
        for (dy in -1..1) for (dx in -1..1) {
            val px = x + dx
            val py = y + dy
            if (px in 0 until width && py in 0 until height) tried[py * width + px] = true
        }
    }

    /** The fill's coverage inside its bounds as white ARGB pixels, the bucket mask's layout; empty when none. */
    fun maskPixels(): IntArray {
        if (isEmpty) return IntArray(0)
        val cropWidth = right - left + 1
        val result = IntArray(cropWidth * (bottom - top + 1))
        for (y in top..bottom) for (x in left..right) {
            val value = coverage[y * width + x].toInt() and 0xff
            if (value != 0) result[(y - top) * cropWidth + (x - left)] = (value shl 24) or 0xffffff
        }
        return result
    }

    fun coverageAt(x: Int, y: Int): Int = coverage[y * width + x].toInt() and 0xff
}
