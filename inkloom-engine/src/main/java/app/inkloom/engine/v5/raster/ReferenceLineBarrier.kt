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
 *
 * On a large page the memory stays bounded: the ink is kept in 128 px tiles, only where there is
 * some; areas are kept as one bit per pixel of their bounds, and at most [MAX_FOUND_BYTES] of them.
 */
class ReferenceLineBarrier private constructor(val width: Int, val height: Int, private val tiles: Array<ByteArray?>) {
    constructor(width: Int, height: Int, ink: ByteArray) : this(width, height, Builder(width, height).apply {
        require(ink.size == width * height) { "ink does not match $width x $height" }
        for (y in 0 until height) inkRow(y, ink, y * width)
    }.tiles)

    /** Builds the ink row by row, so no page-sized buffer is needed. */
    class Builder(val width: Int, val height: Int) {
        init { require(width > 0 && height > 0) { "empty reference" } }
        private val columns = (width + TILE - 1) / TILE
        internal val tiles = arrayOfNulls<ByteArray>(columns * ((height + TILE - 1) / TILE))

        private fun put(x: Int, y: Int, value: Int) {
            val key = (y / TILE) * columns + x / TILE
            val tile = tiles[key] ?: ByteArray(TILE * TILE).also { tiles[key] = it }
            tile[(y % TILE) * TILE + x % TILE] = value.toByte()
        }

        /** Row [y] from unpremultiplied ARGB colours. */
        fun argbRow(y: Int, argb: IntArray) {
            for (x in 0 until width) { val value = inkOf(argb[x]); if (value != 0) put(x, y, value) }
        }

        internal fun inkRow(y: Int, ink: ByteArray, offset: Int) {
            for (x in 0 until width) { val value = ink[offset + x].toInt() and 0xff; if (value != 0) put(x, y, value) }
        }

        /** A solid line at ([x], [y]) (a vector centre line). */
        fun line(x: Int, y: Int) = put(x, y, 255)

        fun build() = ReferenceLineBarrier(width, height, tiles)
    }

    private val columns = (width + TILE - 1) / TILE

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

    /** The paintable area within [bounds]: one bit per pixel, row-major. */
    class Area internal constructor(val bounds: PixelRect, internal val bits: LongArray) {
        fun contains(x: Int, y: Int): Boolean =
            x in bounds.left until bounds.right && y in bounds.top until bounds.bottom &&
                bits.bit((y - bounds.top) * bounds.width + x - bounds.left)

        /** 255 inside, 0 outside. */
        fun alphaAt(x: Int, y: Int): Int = if (contains(x, y)) 255 else 0
    }

    private class Core(val area: Area, val tolerance: Int, val seedInk: Int) {
        fun contains(x: Int, y: Int) = area.contains(x, y)
    }

    private class Found(val core: Core, val options: Options, val area: Area) {
        val bytes: Long get() = area.bits.size * 8L + if (area === core.area) 0 else core.area.bits.size * 8L
    }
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
        // The newest area always stays; older ones go once the kept areas pass the byte budget.
        while (found.size > 1 && (found.size > MAX_FOUND || found.sumOf { it.bytes } > MAX_FOUND_BYTES)) found.removeLast()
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

    private fun inkAt(x: Int, y: Int): Int {
        val tile = tiles[(y / TILE) * columns + x / TILE] ?: return 0
        return tile[(y % TILE) * TILE + x % TILE].toInt() and 0xff
    }

    private fun inkAt(index: Int): Int { val y = index / width; return inkAt(index - y * width, y) }

    /** Scanline flood of the pixels within [tolerance] of the start pixel's ink. */
    private fun flood(startX: Int, startY: Int, tolerance: Int): Core {
        val seed = inkAt(startX, startY)
        val visited = LongArray((width * height + 63) / 64)
        fun seen(index: Int) = visited[index ushr 6] and (1L shl (index and 63)) != 0L
        fun mark(index: Int) { visited[index ushr 6] = visited[index ushr 6] or (1L shl (index and 63)) }
        fun same(index: Int) = abs(inkAt(index) - seed) <= tolerance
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
        val inside = LongArray(bitWords(bounds.width, bounds.height))
        for (y in top until bottom) for (x in left until right) {
            if (seen(y * width + x)) inside.setBit((y - top) * bounds.width + x - left)
        }
        return Core(Area(bounds, inside), tolerance, seed)
    }

    private fun scaled(core: Core, options: Options): Area {
        val steps = options.areaScalingPixels
        if (steps == 0) return core.area
        val reach = abs(steps)
        val coreBounds = core.area.bounds
        val bounds = PixelRect(
            (coreBounds.left - reach).coerceAtLeast(0), (coreBounds.top - reach).coerceAtLeast(0),
            (coreBounds.right + reach).coerceAtMost(width), (coreBounds.bottom + reach).coerceAtMost(height),
        )
        val area = BooleanArray(bounds.width * bounds.height)
        for (y in coreBounds.top until coreBounds.bottom) for (x in coreBounds.left until coreBounds.right) {
            if (core.contains(x, y)) area[(y - bounds.top) * bounds.width + x - bounds.left] = true
        }
        if (steps > 0) grow(area, bounds, steps, options.scaling, into = false)
        else {
            // Shrinking is growing the outside back in; the page edge does not count as outside.
            for (index in area.indices) area[index] = !area[index]
            grow(area, bounds, reach, if (options.scaling == Scaling.DARKEST) Scaling.ROUND else options.scaling, into = true)
            for (index in area.indices) area[index] = !area[index]
        }
        return Area(bounds, LongArray(bitWords(bounds.width, bounds.height)).also { bits ->
            for (index in area.indices) if (area[index]) bits.setBit(index)
        })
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
        /** Areas kept between dabs and strokes, and the bytes they may hold together. */
        private const val MAX_FOUND = 16
        private const val MAX_FOUND_BYTES = 32L shl 20
        private const val TILE = 128

        private fun bitWords(width: Int, height: Int) = ((width.toLong() * height + 63) / 64).toInt()
        private fun LongArray.setBit(index: Int) { this[index ushr 6] = this[index ushr 6] or (1L shl index) }
        private fun LongArray.bit(index: Int) = this[index ushr 6] and (1L shl index) != 0L

        /** Line strength of one unpremultiplied ARGB reference pixel: darkness times alpha. */
        fun inkOf(argb: Int): Int {
            val alpha = argb ushr 24
            val luma = (54 * (argb ushr 16 and 0xff) + 183 * (argb ushr 8 and 0xff) + 19 * (argb and 0xff)) ushr 8
            return alpha * (255 - luma) / 255
        }

        fun fromArgb(argb: IntArray, width: Int, height: Int): ReferenceLineBarrier = Builder(width, height).apply {
            require(argb.size == width * height) { "colours do not match $width x $height" }
            val row = IntArray(width)
            for (y in 0 until height) { argb.copyInto(row, 0, y * width, y * width + width); argbRow(y, row) }
        }.build()
    }
}
