package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.PixelRect
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sqrt

/**
 * The part of the page under a blend brush, held as premultiplied floats (alpha, red, green, blue,
 * 0..255) for as long as the stroke stays in it. A stroke works on each pixel hundreds of times;
 * rounding to whole levels each time would stop light paint from moving at all.
 */
internal class BlendWindow {
    var bounds = PixelRect(0, 0, 0, 0)
        private set
    /** Everything changed since the last [store]; null when nothing is. */
    var dirty: PixelRect? = null
        private set
    private var values = FloatArray(0)
    private var spare = FloatArray(0)
    /** The selection's share of each pixel, or null without one. */
    private var selected: FloatArray? = null

    private val width get() = bounds.width
    private val height get() = bounds.height

    /**
     * Moves the window to [next], whose page pixels are [pixels] (premultiplied). A pixel it already
     * held keeps its finer value while the page still agrees with it.
     */
    fun open(next: PixelRect, pixels: IntArray, selection: FloatArray?) {
        check(dirty == null) { "Store the window before moving it" }
        val count = next.width * next.height * CHANNELS
        val old = values
        val oldBounds = bounds
        val into = if (spare.size >= count) spare else FloatArray(count)
        for (index in 0 until next.width * next.height) {
            val color = pixels[index]
            val at = index * CHANNELS
            into[at] = (color ushr 24).toFloat()
            into[at + 1] = (color ushr 16 and 255).toFloat()
            into[at + 2] = (color ushr 8 and 255).toFloat()
            into[at + 3] = (color and 255).toFloat()
        }
        val kept = next.intersect(oldBounds)
        for (y in kept.top until kept.bottom) for (x in kept.left until kept.right) {
            val from = ((y - oldBounds.top) * oldBounds.width + x - oldBounds.left) * CHANNELS
            val to = ((y - next.top) * next.width + x - next.left) * CHANNELS
            var same = true
            for (channel in 0 until CHANNELS) if (abs(old[from + channel] - into[to + channel]) > .51f) { same = false; break }
            if (same) for (channel in 0 until CHANNELS) into[to + channel] = old[from + channel]
        }
        spare = old
        values = into
        bounds = next
        selected = selection
    }

    /**
     * The changed part as premultiplied page pixels in [pixels] (which holds what the page has
     * there), and nothing left to store. [keepAlpha] gives every pixel the page's own alpha.
     */
    fun store(pixels: IntArray, keepAlpha: Boolean) {
        val area = dirty ?: return
        for (y in area.top until area.bottom) for (x in area.left until area.right) {
            val at = ((y - bounds.top) * width + x - bounds.left) * CHANNELS
            val out = (y - area.top) * area.width + x - area.left
            if (keepAlpha) {
                val alpha = pixels[out] ushr 24
                if (alpha == 0 || values[at] < .5f) {
                    // Nothing to paint on, or no colour arrived: the page's own pixel stays.
                    for (channel in 0 until CHANNELS) values[at + channel] = (pixels[out] ushr (24 - channel * 8) and 255).toFloat()
                    continue
                }
                val scale = alpha / values[at]
                for (channel in 0 until CHANNELS) values[at + channel] *= scale
            }
            val alpha = (values[at] + .5f).toInt().coerceIn(0, 255)
            fun channel(index: Int) = (values[at + index] + .5f).toInt().coerceIn(0, alpha)
            pixels[out] = (alpha shl 24) or (channel(1) shl 16) or (channel(2) shl 8) or channel(3)
        }
        dirty = null
    }

    private fun touch(area: PixelRect) {
        if (!area.isEmpty) dirty = dirty?.union(area) ?: area
    }

    private fun footprint(dab: BlendDab, x: Int, y: Int) =
        PixelRect(x - dab.reach, y - dab.reach, x + dab.reach + 1, y + dab.reach + 1).intersect(bounds)

    /**
     * One step of a smear to page pixel ([x], [y]): every pixel under the brush takes [move] of the
     * one ([dx], [dy]) behind it, then [tint] of [color] (premultiplied, [CHANNELS] values). Both are
     * per pixel of [dab]. Whole-pixel steps leave the paint as sharp as it was.
     */
    fun smear(dab: BlendDab, x: Int, y: Int, dx: Int, dy: Int, move: FloatArray, tint: FloatArray?, color: FloatArray) {
        // A pixel whose source is off the page (or outside the window) has nothing to take.
        val area = footprint(dab, x, y).intersect(PixelRect(bounds.left + dx, bounds.top + dy, bounds.right + dx, bounds.bottom + dy))
        if (area.isEmpty) return
        touch(area)
        val stride = width
        val behind = (dy * stride + dx) * CHANNELS
        val data = values
        val inside = selected
        val firstX = area.left - (x - dab.reach)
        // Against the direction of travel, so each source is still unmoved when it is read.
        val rows = if (dy > 0) area.bottom - 1 downTo area.top else area.top until area.bottom
        val backwards = dy == 0 && dx > 0
        for (row in rows) {
            val dabRow = (row - (y - dab.reach)) * dab.side + firstX
            val start = (row - bounds.top) * stride + area.left - bounds.left
            for (step in 0 until area.width) {
                val column = if (backwards) area.width - 1 - step else step
                var weight = move[dabRow + column]
                var paint = if (tint == null) 0f else tint[dabRow + column]
                if (weight <= 0f && paint <= 0f) continue
                val at = (start + column) * CHANNELS
                if (inside != null) {
                    val here = inside[start + column]
                    weight *= here * inside[(at - behind) / CHANNELS]
                    paint *= here
                }
                for (channel in at until at + CHANNELS) {
                    val moved = data[channel] + (data[channel - behind] - data[channel]) * weight
                    data[channel] = moved + (color[channel - at] - moved) * paint
                }
            }
        }
    }

    /**
     * One dab of blur at page pixel ([x], [y]): every pixel goes [weight] (per pixel of [dab]) of the
     * way to its surroundings blurred by [sigma] pixels. A wide blur is worked out on a coarser grid.
     */
    fun blur(dab: BlendDab, x: Int, y: Int, sigma: Float, weight: FloatArray) {
        val area = footprint(dab, x, y)
        if (area.isEmpty || sigma < MIN_SIGMA) return
        val cell = (sigma / CELL_SIGMA).toInt().coerceAtLeast(1)
        // Averaging into cells and reading between them already blurs by this much.
        val own = if (cell == 1) 0f else (cell * cell - 1) / 12f + cell * cell / 6f
        val kernel = kernel(sqrt((sigma * sigma - own).coerceAtLeast(MIN_SIGMA * MIN_SIGMA)) / cell)
        val halo = kernel.size
        val left = Math.floorDiv(area.left, cell) - halo
        val top = Math.floorDiv(area.top, cell) - halo
        val columns = Math.floorDiv(area.right, cell) + halo + 1 - left
        val rows = Math.floorDiv(area.bottom, cell) + halo + 1 - top
        var grid = averaged(left, top, columns, rows, cell)
        grid = convolved(grid, columns, rows, kernel, 1)
        grid = convolved(grid, columns, rows, kernel, columns)
        touch(area)
        val inside = selected
        for (row in area.top until area.bottom) for (column in area.left until area.right) {
            var share = weight[(row - y + dab.reach) * dab.side + column - x + dab.reach]
            if (share <= 0f) continue
            val index = (row - bounds.top) * width + column - bounds.left
            if (inside != null) share *= inside[index]
            val at = index * CHANNELS
            if (cell == 1) {
                val from = ((row - top) * columns + column - left) * CHANNELS
                for (channel in 0 until CHANNELS) values[at + channel] += (grid[from + channel] - values[at + channel]) * share
            } else {
                val u = (column + .5f) / cell - .5f - left
                val v = (row + .5f) / cell - .5f - top
                val u0 = floor(u).toInt()
                val v0 = floor(v).toInt()
                val fu = u - u0
                val fv = v - v0
                val from = (v0 * columns + u0) * CHANNELS
                val below = from + columns * CHANNELS
                for (channel in 0 until CHANNELS) {
                    val upper = grid[from + channel] + (grid[from + CHANNELS + channel] - grid[from + channel]) * fu
                    val lower = grid[below + channel] + (grid[below + CHANNELS + channel] - grid[below + channel]) * fu
                    values[at + channel] += (upper + (lower - upper) * fv - values[at + channel]) * share
                }
            }
        }
    }

    /** The means of square cells of the page, [cell] pixels wide; past the window its edge goes on. */
    private fun averaged(left: Int, top: Int, columns: Int, rows: Int, cell: Int): FloatArray {
        val grid = FloatArray(columns * rows * CHANNELS)
        val share = 1f / (cell * cell)
        for (row in 0 until rows) for (line in 0 until cell) {
            val y = ((top + row) * cell + line - bounds.top).coerceIn(0, height - 1) * width
            for (column in 0 until columns) {
                val to = (row * columns + column) * CHANNELS
                for (dot in 0 until cell) {
                    val from = (y + ((left + column) * cell + dot - bounds.left).coerceIn(0, width - 1)) * CHANNELS
                    for (channel in 0 until CHANNELS) grid[to + channel] += values[from + channel] * share
                }
            }
        }
        return grid
    }

    /** [grid] convolved along one axis; [step] cells lie between neighbours on it. */
    private fun convolved(grid: FloatArray, columns: Int, rows: Int, kernel: FloatArray, step: Int): FloatArray {
        val out = FloatArray(grid.size)
        val along = if (step == 1) columns else rows
        val stride = step * CHANNELS
        for (index in 0 until columns * rows) {
            val place = if (step == 1) index % columns else index / columns
            val at = index * CHANNELS
            for (channel in at until at + CHANNELS) out[channel] = grid[channel] * kernel[0]
            for (offset in 1 until kernel.size) {
                val before = at - minOf(offset, place) * stride
                val after = at + minOf(offset, along - 1 - place) * stride
                for (channel in 0 until CHANNELS) out[at + channel] += (grid[before + channel] + grid[after + channel]) * kernel[offset]
            }
        }
        return out
    }

    companion object {
        const val CHANNELS = 4
        private const val MIN_SIGMA = .2f
        /** The widest blur, in cells, before the grid gets coarser. */
        private const val CELL_SIGMA = 2.5f

        /** Half of a Gaussian, the middle first; both halves together sum to 1. */
        private fun kernel(sigma: Float): FloatArray {
            val reach = ceil(sigma * 3f).toInt().coerceAtLeast(1)
            val half = FloatArray(reach + 1) { exp(-(it * it) / (2f * sigma * sigma)) }
            val sum = half[0] + 2f * (half.sum() - half[0])
            for (index in half.indices) half[index] /= sum
            return half
        }

        /** Page pixels past the brush that a blur of [sigma] reads. */
        fun blurHalo(sigma: Float): Int = ceil(sigma * 3f + 2f * (sigma / CELL_SIGMA).coerceAtLeast(1f)).toInt() + 1
    }
}
