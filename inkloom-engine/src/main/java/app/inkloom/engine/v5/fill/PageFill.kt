package app.inkloom.engine.v5.fill

import android.graphics.Bitmap
import app.inkloom.engine.v5.surface.MaskComposeMode
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect

/**
 * The paint bucket in page pixels on a page too large to read as one bitmap. The page is rendered
 * in bands of rows; each pixel becomes one bit ("fills or not"), the flood runs on those bits, and
 * the coverage goes straight into sparse mask tiles. Working memory is three page bitsets and one
 * band: about 40 MiB on an 8192 px square page, where one whole-page bitmap alone is 256 MiB.
 *
 * Which pixels fill, and the soft edge, are the native fill's own rules (per-channel difference
 * from the target colour within the tolerance; an anti-aliased rim only on a real transition).
 */
object PageFill {
    const val BAND_ROWS = 256

    /** Working memory one fill may take; a page beyond it keeps the sampled fill. */
    const val BUDGET_BYTES = 96L shl 20

    /** Draws rows from [top] of the page into [band] (cleared, page width wide); false if it cannot. */
    fun interface Renderer { fun render(band: Bitmap, top: Int): Boolean }

    fun workingBytes(width: Int, height: Int): Long =
        3L * bitWords(width, height) * 8 + 8L * width * (BAND_ROWS + 2)

    /**
     * The areas at [seeds] (page pixels, packed by [seed]) as one coverage mask of [width] × [height],
     * or null when nothing fills, the seeds touch different colours, or the page cannot be rendered.
     * With [connectedOnly] off every pixel of the touched colour fills, with a hard edge, as the
     * sampled fill does.
     */
    fun coverage(
        width: Int,
        height: Int,
        seeds: List<Long>,
        tolerance: Int,
        targetColor: Int?,
        antiAlias: Boolean,
        connectedOnly: Boolean = true,
        render: Renderer,
    ): MaskTileSurface? {
        require(width > 0 && height > 0)
        val inside = seeds.filter { x(it) in 0 until width && y(it) in 0 until height }
        if (inside.isEmpty() || workingBytes(width, height) > BUDGET_BYTES) return null
        val limit = tolerance.coerceIn(0, 255)
        val bands = Bands(width, height, render)
        try {
            val target = targetColor ?: run {
                val colours = inside.map { bands.pixel(x(it), y(it)) ?: return null }.distinct()
                colours.singleOrNull() ?: return null
            }
            val fillable = LongArray(bitWords(width, height))
            var top = 0
            while (top < height) {
                val rows = minOf(BAND_ROWS, height - top)
                val pixels = bands.rows(top, rows) ?: return null
                for (index in 0 until rows * width) {
                    if (BucketRegion.difference(pixels[index], target) <= limit) fillable.setBit(top * width + index)
                }
                top += rows
            }
            val covered = LongArray(fillable.size)
            val area = Flood(width, height, fillable, covered)
            if (connectedOnly) inside.forEach { area.from(x(it), y(it)) }
            else if (inside.any { fillable.bit(y(it) * width + x(it)) }) area.everything()
            if (area.isEmpty) return null
            return write(width, height, area, covered, bands.takeIf { antiAlias && connectedOnly }, target, limit)
        } finally {
            bands.recycle()
        }
    }

    fun seed(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
    private fun x(seed: Long) = (seed ushr 32).toInt()
    private fun y(seed: Long) = seed.toInt()

    private fun bitWords(width: Int, height: Int) = ((width.toLong() * height + 63) / 64).toInt()
    private fun LongArray.setBit(index: Int) { this[index ushr 6] = this[index ushr 6] or (1L shl index) }
    private fun LongArray.bit(index: Int) = this[index ushr 6] and (1L shl index) != 0L

    /** The page in bands of rows, each rendered once into one reused bitmap. */
    private class Bands(val width: Int, val height: Int, val render: Renderer) {
        private val bitmap = Bitmap.createBitmap(width, BAND_ROWS + 2, Bitmap.Config.ARGB_8888)
        private val pixels = IntArray(width * (BAND_ROWS + 2))

        /** Unpremultiplied colours of rows [top] until [top] + [rows] (inside the page), row-major. */
        fun rows(top: Int, rows: Int): IntArray? {
            require(rows in 1..BAND_ROWS + 2 && top >= 0 && top + rows <= height)
            bitmap.eraseColor(0)
            if (!render.render(bitmap, top)) return null
            bitmap.getPixels(pixels, 0, width, 0, 0, width, rows)
            return pixels
        }

        fun pixel(x: Int, y: Int): Int? = rows(y, 1)?.get(x)

        fun recycle() = bitmap.recycle()
    }

    /** Scanline flood on page bits; [covered] gathers every area reached. */
    private class Flood(val width: Int, val height: Int, val fillable: LongArray, val covered: LongArray) {
        var left = width; var top = height; var right = -1; var bottom = -1
        val isEmpty: Boolean get() = right < left
        private var stack = IntArray(1024)
        private var size = 0

        private fun open(index: Int) = fillable.bit(index) && !covered.bit(index)

        private fun push(index: Int) {
            if (size == stack.size) stack = stack.copyOf(size * 2)
            stack[size++] = index
        }

        /** Every fillable pixel, connected or not. */
        fun everything() {
            fillable.copyInto(covered)
            for (y in 0 until height) {
                val row = y * width
                var first = -1; var last = -1
                for (x in 0 until width) if (fillable.bit(row + x)) { if (first < 0) first = x; last = x }
                if (first < 0) continue
                if (first < left) left = first; if (last > right) right = last
                if (y < top) top = y; bottom = y
            }
        }

        fun from(seedX: Int, seedY: Int) {
            val seed = seedY * width + seedX
            if (!open(seed)) return
            push(seed)
            while (size > 0) {
                val index = stack[--size]
                if (!open(index)) continue
                val y = index / width
                val row = y * width
                var start = index - row
                while (start > 0 && open(row + start - 1)) start--
                var end = index - row
                while (end + 1 < width && open(row + end + 1)) end++
                for (x in start..end) covered.setBit(row + x)
                if (start < left) left = start; if (end > right) right = end
                if (y < top) top = y; if (y > bottom) bottom = y
                if (y > 0) spans(row - width, start, end)
                if (y + 1 < height) spans(row + width, start, end)
            }
        }

        /** One seed per run of open pixels in the neighbouring row. */
        private fun spans(row: Int, start: Int, end: Int) {
            var inRun = false
            for (x in start..end) {
                val candidate = open(row + x)
                if (candidate && !inRun) push(row + x)
                inRun = candidate
            }
        }
    }

    private fun write(width: Int, height: Int, area: Flood, covered: LongArray, bands: Bands?, target: Int, limit: Int): MaskTileSurface {
        val surface = MaskTileSurface(width, height)
        // The soft rim reaches one pixel beyond the covered pixels.
        val rim = if (bands == null) 0 else 1
        val left = (area.left - rim).coerceAtLeast(0); val right = (area.right + rim).coerceAtMost(width - 1)
        val top = (area.top - rim).coerceAtLeast(0); val bottom = (area.bottom + rim).coerceAtMost(height - 1)
        val outWidth = right - left + 1
        surface.beginWrite("page fill").use { write ->
            var bandTop = top
            while (bandTop <= bottom) {
                val rows = minOf(BAND_ROWS, bottom - bandTop + 1)
                val alpha = ByteArray(outWidth * rows)
                val above = (bandTop - 1).coerceAtLeast(0)
                val pixels = bands?.rows(above, minOf(rows + 2, height - above))
                for (ry in 0 until rows) {
                    val y = bandTop + ry
                    for (x in left..right) {
                        val value = if (covered.bit(y * width + x)) 255
                            else if (pixels != null) rimAlpha(pixels, width, height, x, y, above, covered, target, limit) else 0
                        alpha[ry * outWidth + x - left] = value.toByte()
                    }
                }
                write.composeAlpha(PixelRect(left, bandTop, right + 1, bandTop + rows), alpha, mode = MaskComposeMode.REPLACE)
                bandTop += rows
            }
            write.commit().close()
        }
        return surface
    }

    /** The native fill's anti-aliased rim: a pixel between the fill and something clearly further from its colour. */
    private fun rimAlpha(pixels: IntArray, width: Int, height: Int, x: Int, y: Int, above: Int,
                         covered: LongArray, target: Int, limit: Int): Int {
        val difference = BucketRegion.difference(pixels[(y - above) * width + x], target)
        if (difference <= limit || difference >= 255) return 0
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val ix = x + dx; val iy = y + dy; val ox = x - dx; val oy = y - dy
            if (ix !in 0 until width || iy !in 0 until height || ox !in 0 until width || oy !in 0 until height) continue
            if (!covered.bit(iy * width + ix)) continue
            if (BucketRegion.difference(pixels[(oy - above) * width + ox], target) >= difference + 32)
                return 255 * (255 - difference) / (255 - limit)
        }
        return 0
    }
}
