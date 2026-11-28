package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.surface.PixelRect
import kotlin.math.abs

/**
 * The lines of the reference layers as a brush's Anti-overflow sees them (Clip Studio Paint's
 * "Do not cross lines of reference layer").
 *
 * [ink] holds one byte per document pixel: how strongly the reference reads as line there, 0 for
 * empty or white, 255 for solid black. Each dab may paint only the closed area under its centre:
 * the 4-connected pixels whose ink is within Color margin of the centre pixel's. Area scaling then
 * grows or shrinks that area. Areas found are kept, so a stroke that comes back to one, and later
 * strokes in it, cost nothing.
 */
class ReferenceLineBarrier(val width: Int, val height: Int, private val ink: ByteArray) {
    init {
        require(width > 0 && height > 0) { "empty reference" }
        require(ink.size == width * height) { "ink does not match $width x $height" }
    }

    enum class Scaling { ROUND, RECTANGLE, DARKEST }

    data class Options(
        /** 0..1 of the ink range: how far a pixel may differ from the start and still be the same area. */
        val colorMargin: Float = .1f,
        /** Pixels to grow (positive) or shrink (negative) the area by. */
        val areaScalingPixels: Int = 0,
        val scaling: Scaling = Scaling.ROUND,
    ) {
        init {
            require(colorMargin.isFinite() && colorMargin in 0f..1f) { "colorMargin must be 0..1" }
            require(areaScalingPixels in -MAX_SCALING..MAX_SCALING) { "areaScalingPixels must be within $MAX_SCALING" }
        }
    }

    /** The paintable area: 255 inside, 0 outside, row-major within [bounds]. */
    class Area(val bounds: PixelRect, val alpha: ByteArray) {
        fun alphaAt(x: Int, y: Int): Int =
            if (x !in bounds.left until bounds.right || y !in bounds.top until bounds.bottom) 0
            else alpha[(y - bounds.top) * bounds.width + x - bounds.left].toInt() and 0xff
    }

    private class Core(val bounds: PixelRect, val inside: BooleanArray, val tolerance: Int, val seedInk: Int) {
        fun contains(x: Int, y: Int): Boolean =
            x in bounds.left until bounds.right && y in bounds.top until bounds.bottom &&
                inside[(y - bounds.top) * bounds.width + x - bounds.left]
    }

    private class Found(val core: Core, val options: Options, val area: Area)
    private val found = ArrayDeque<Found>()

    /** The area a dab centred at ([x], [y]) may paint; null when the point is off the page. */
    @Synchronized
    fun area(x: Int, y: Int, options: Options): Area? {
        if (x !in 0 until width || y !in 0 until height) return null
        val tolerance = (options.colorMargin * 255f + .5f).toInt()
        val seed = inkAt(x, y)
        val hit = found.firstOrNull { it.core.tolerance == tolerance && it.core.seedInk == seed && it.core.contains(x, y) }
        if (hit != null && hit.options == options) return hit.area
        val core = hit?.core ?: flood(x, y, tolerance)
        val area = scaled(core, options)
        found.addFirst(Found(core, options, area))
        while (found.size > MAX_FOUND) found.removeLast()
        return area
    }

    /** The area under a dab's centre; none when the centre is on a line, so a line is never painted over. */
    private fun areaUnlessLine(x: Int, y: Int, options: Options): Area? {
        if (x !in 0 until width || y !in 0 until height) return null
        if (inkAt(x, y) > (options.colorMargin * 255f + .5f).toInt()) return null
        return area(x, y, options)
    }

    /** CSP's rule as a [DabClip]: each pixel is painted only when it lies in the area of the dab's centre. */
    fun clip(options: Options): DabClip = object : DabClip {
        @Volatile private var last: Area? = null
        @Volatile private var lastCentre = -1L

        override fun alphaAt(x: Int, y: Int, centreX: Float, centreY: Float): Float {
            val cx = centreX.toInt()
            val cy = centreY.toInt()
            val key = (cx.toLong() shl 32) or (cy.toLong() and 0xffffffffL)
            val area = if (key == lastCentre) last else areaUnlessLine(cx, cy, options).also { last = it; lastCentre = key }
            return (area?.alphaAt(x, y) ?: 0) / 255f
        }
    }

    private fun inkAt(x: Int, y: Int) = ink[y * width + x].toInt() and 0xff

    /** Scanline flood of the pixels within [tolerance] of the start pixel's ink. */
    private fun flood(startX: Int, startY: Int, tolerance: Int): Core {
        val seed = inkAt(startX, startY)
        val visited = LongArray((width * height + 63) / 64)
        fun seen(index: Int) = visited[index ushr 6] and (1L shl (index and 63)) != 0L
        fun mark(index: Int) { visited[index ushr 6] = visited[index ushr 6] or (1L shl (index and 63)) }
        fun same(index: Int) = abs((ink[index].toInt() and 0xff) - seed) <= tolerance
        var left = startX; var right = startX + 1; var top = startY; var bottom = startY + 1
        val stack = IntStack()
        stack.push(startY * width + startX)
        while (stack.size > 0) {
            val start = stack.pop()
            if (seen(start)) continue
            val y = start / width
            val row = y * width
            var x0 = start - row
            while (x0 > 0 && !seen(row + x0 - 1) && same(row + x0 - 1)) x0--
            var x1 = start - row
            while (x1 < width - 1 && !seen(row + x1 + 1) && same(row + x1 + 1)) x1++
            for (x in x0..x1) mark(row + x)
            if (x0 < left) left = x0
            if (x1 + 1 > right) right = x1 + 1
            if (y < top) top = y
            if (y + 1 > bottom) bottom = y + 1
            for (ny in intArrayOf(y - 1, y + 1)) {
                if (ny !in 0 until height) continue
                val nextRow = ny * width
                var x = x0
                while (x <= x1) {
                    val index = nextRow + x
                    if (!seen(index) && same(index)) {
                        stack.push(index)
                        // One push per run of matching pixels.
                        while (x < x1 && !seen(nextRow + x + 1) && same(nextRow + x + 1)) x++
                    }
                    x++
                }
            }
        }
        val bounds = PixelRect(left, top, right, bottom)
        val inside = BooleanArray(bounds.width * bounds.height)
        for (y in top until bottom) for (x in left until right) {
            if (seen(y * width + x)) inside[(y - top) * bounds.width + x - left] = true
        }
        return Core(bounds, inside, tolerance, seed)
    }

    private fun scaled(core: Core, options: Options): Area {
        val steps = options.areaScalingPixels
        if (steps == 0) return Area(core.bounds, toAlpha(core.inside))
        val reach = abs(steps)
        val bounds = PixelRect(
            (core.bounds.left - reach).coerceAtLeast(0), (core.bounds.top - reach).coerceAtLeast(0),
            (core.bounds.right + reach).coerceAtMost(width), (core.bounds.bottom + reach).coerceAtMost(height),
        )
        val area = BooleanArray(bounds.width * bounds.height)
        for (y in core.bounds.top until core.bounds.bottom) for (x in core.bounds.left until core.bounds.right) {
            if (core.contains(x, y)) area[(y - bounds.top) * bounds.width + x - bounds.left] = true
        }
        if (steps > 0) grow(area, bounds, steps, options.scaling, into = false)
        else {
            // Shrinking is growing the outside back in; the page edge does not count as outside.
            for (index in area.indices) area[index] = !area[index]
            grow(area, bounds, reach, if (options.scaling == Scaling.DARKEST) Scaling.ROUND else options.scaling, into = true)
            for (index in area.indices) area[index] = !area[index]
        }
        return Area(bounds, toAlpha(area))
    }

    /**
     * Grows [set] by [steps]. ROUND alternates 4- and 8-neighbour steps (a near-round octagon),
     * RECTANGLE takes 8-neighbour steps (a square). DARKEST only climbs to neighbours at least as
     * dark as the pixel it grows from, so it stops at the middle of a line.
     */
    private fun grow(set: BooleanArray, bounds: PixelRect, steps: Int, scaling: Scaling, into: Boolean) {
        val w = bounds.width
        val h = bounds.height
        var frontier = IntStack()
        for (index in set.indices) if (set[index] && hasOutsideNeighbour(set, index, w, h)) frontier.push(index)
        var step = 1
        while (step <= steps && frontier.size > 0) {
            val diagonal = scaling != Scaling.ROUND || step % 2 == 0
            val next = IntStack()
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                val x = index % w
                val y = index / w
                val from = if (scaling == Scaling.DARKEST) inkAt(bounds.left + x, bounds.top + y) else 0
                for (dy in -1..1) for (dx in -1..1) {
                    if ((dx == 0 && dy == 0) || (!diagonal && dx != 0 && dy != 0)) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx !in 0 until w || ny !in 0 until h) continue
                    val neighbour = ny * w + nx
                    if (set[neighbour]) continue
                    if (scaling == Scaling.DARKEST && !into && inkAt(bounds.left + nx, bounds.top + ny) < from) continue
                    set[neighbour] = true
                    next.push(neighbour)
                }
            }
            // A ROUND step that skipped diagonals lets those pixels try again on the next step.
            if (!diagonal) for (at in 0 until frontier.size) next.push(frontier[at])
            frontier = next
            step++
        }
    }

    private fun hasOutsideNeighbour(set: BooleanArray, index: Int, w: Int, h: Int): Boolean {
        val x = index % w
        val y = index / w
        for (dy in -1..1) for (dx in -1..1) {
            val nx = x + dx
            val ny = y + dy
            if (nx in 0 until w && ny in 0 until h && !set[ny * w + nx]) return true
        }
        return false
    }

    private fun toAlpha(set: BooleanArray) = ByteArray(set.size) { if (set[it]) 255.toByte() else 0 }

    private class IntStack {
        private var values = IntArray(256)
        var size = 0
            private set
        fun push(value: Int) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }
        fun pop(): Int = values[--size]
        operator fun get(index: Int): Int = values[index]
    }

    companion object {
        const val MAX_SCALING = 64
        /** Areas kept between dabs and strokes. */
        private const val MAX_FOUND = 16

        /** Line strength of one unpremultiplied ARGB reference pixel: darkness times alpha. */
        fun inkOf(argb: Int): Int {
            val alpha = argb ushr 24
            val luma = (54 * (argb ushr 16 and 0xff) + 183 * (argb ushr 8 and 0xff) + 19 * (argb and 0xff)) ushr 8
            return alpha * (255 - luma) / 255
        }

        fun fromArgb(argb: IntArray, width: Int, height: Int): ReferenceLineBarrier =
            ReferenceLineBarrier(width, height, ByteArray(width * height) { inkOf(argb[it]).toByte() })
    }
}
