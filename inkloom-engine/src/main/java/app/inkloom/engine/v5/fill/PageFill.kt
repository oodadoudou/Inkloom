package app.inkloom.engine.v5.fill

import android.graphics.Bitmap
import app.inkloom.engine.v5.surface.MaskComposeMode
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect

/**
 * The paint bucket in page pixels on a page too large to read as one bitmap. The page is rendered
 * in bands of rows; each pixel keeps one byte, its difference from the target colour, the flood runs
 * on those bytes, and the coverage goes straight into sparse mask tiles. The bytes are kept in
 * tiles, and a tile of one value (open paper, the inside of a line) as that value alone, so working
 * memory is one bit a pixel, one band and the bytes of the tiles where colours change: a few MiB
 * past the 8 MiB of bits on a drawn 8192 px square page, where one whole-page bitmap alone is
 * 256 MiB. [workingBytes] is the worst case, every tile varied.
 *
 * Which pixels fill, and the soft edge, are the native fill's own rules (per-channel difference
 * from the target colour within the tolerance; an anti-aliased rim only on a real transition).
 *
 * Drawing the bands needs the UI thread; [Differences] can be filled one band at a time, and
 * [coverage] on finished differences touches no view state, so it may run on a worker.
 */
object PageFill {
    const val BAND_ROWS = 256

    /** Working memory one fill may take; a page beyond it keeps the sampled fill. */
    const val BUDGET_BYTES = 96L shl 20

    /** Draws rows from [top] of the page into [band] (cleared, page width wide); false if it cannot. */
    fun interface Renderer { fun render(band: Bitmap, top: Int): Boolean }

    fun workingBytes(width: Int, height: Int): Long =
        width.toLong() * height + bitWords(width, height) * 8L + 8L * width * BAND_ROWS

    /**
     * Each pixel's difference from [target] (unpremultiplied ARGB), gathered band by band with [add]
     * until [complete].
     */
    class Differences(val width: Int, val height: Int, val target: Int) {
        internal val values = DifferenceTiles(width, height)
        /** Rows gathered so far, from the top. */
        var rows = 0
            private set
        val complete: Boolean get() = rows == height

        /** The next [count] rows' unpremultiplied colours, row-major, [width] a row. */
        fun add(pixels: IntArray, count: Int) {
            require(count in 1..height - rows && pixels.size >= count * width)
            for (row in 0 until count) for (x in 0 until width)
                values.set(x, rows + row, BucketRegion.difference(pixels[row * width + x], target))
            rows += count
            values.settleAbove(rows)
        }
    }

    /**
     * One byte a pixel of a [width] × [height] page in [TILE] px square tiles; once its rows are all
     * written ([settleAbove]), a tile of one value keeps that value alone.
     */
    internal class DifferenceTiles(val width: Int, val height: Int) {
        private val across = (width + TILE - 1) / TILE
        private val down = (height + TILE - 1) / TILE
        private val tiles = arrayOfNulls<ByteArray>(across * down)
        private val uniform = ByteArray(across * down)
        private var settledRows = 0

        /** Bytes held by varied tiles. */
        val retainedBytes: Long get() = tiles.sumOf { it?.size?.toLong() ?: 0L }

        operator fun get(index: Int): Int {
            val y = index / width
            return get(index - y * width, y)
        }

        fun get(x: Int, y: Int): Int {
            val at = (y shr SHIFT) * across + (x shr SHIFT)
            val tile = tiles[at] ?: return uniform[at].toInt() and 255
            return tile[((y and MASK) shl SHIFT) or (x and MASK)].toInt() and 255
        }

        fun set(x: Int, y: Int, value: Int) {
            val at = (y shr SHIFT) * across + (x shr SHIFT)
            val tile = tiles[at] ?: ByteArray(TILE * TILE).also { tiles[at] = it }
            tile[((y and MASK) shl SHIFT) or (x and MASK)] = value.toByte()
        }

        /** Keeps each finished tile above row [rows] of one value as that value. */
        fun settleAbove(rows: Int) {
            val finished = if (rows >= height) down else rows / TILE
            for (row in settledRows until finished) for (column in 0 until across) {
                val at = row * across + column
                val tile = tiles[at] ?: continue
                val w = minOf(TILE, width - column * TILE); val h = minOf(TILE, height - row * TILE)
                val first = tile[0]
                var same = true
                for (y in 0 until h) {
                    val start = y shl SHIFT
                    for (x in 0 until w) if (tile[start + x] != first) { same = false; break }
                    if (!same) break
                }
                if (same) { uniform[at] = first; tiles[at] = null }
            }
            settledRows = maxOf(settledRows, finished)
        }

        private companion object {
            const val SHIFT = 6
            const val TILE = 1 shl SHIFT
            const val MASK = TILE - 1
        }
    }

    /**
     * The page drawn in bands by [render] into a [Bitmap] it owns; [next] draws the next band into
     * [differences]. One band at a time lets the drawing share the UI thread.
     */
    class BandReader(private val differences: Differences, private val render: Renderer) : AutoCloseable {
        private val width = differences.width
        private val bitmap = Bitmap.createBitmap(width, minOf(BAND_ROWS, differences.height), Bitmap.Config.ARGB_8888)
        private val pixels = IntArray(width * bitmap.height)

        /** Draws and gathers the next band; false when the page cannot be drawn. */
        fun next(): Boolean {
            val top = differences.rows
            val rows = minOf(bitmap.height, differences.height - top)
            bitmap.eraseColor(0)
            if (!render.render(bitmap, top)) return false
            bitmap.getPixels(pixels, 0, width, 0, 0, width, rows)
            differences.add(pixels, rows)
            return true
        }

        override fun close() = bitmap.recycle()
    }

    /** The unpremultiplied colour at ([x], [y]) of a [width] wide page drawn by [render], or null. */
    fun colourAt(width: Int, x: Int, y: Int, render: Renderer): Int? {
        val row = Bitmap.createBitmap(width, 1, Bitmap.Config.ARGB_8888)
        try {
            row.eraseColor(0)
            return if (render.render(row, y)) row.getPixel(x, 0) else null
        } finally {
            row.recycle()
        }
    }

    /**
     * The target colour of a fill at [seeds]: [targetColor], or the one colour the seeds touch;
     * null when they touch different colours or the page cannot be drawn.
     */
    fun target(width: Int, seeds: List<Long>, targetColor: Int?, render: Renderer): Int? =
        targetColor ?: seeds.map { colourAt(width, x(it), y(it), render) ?: return null }.distinct().singleOrNull()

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
        underLinePixels: Int = 0,
        tileSize: Int = MaskTileSurface.DEFAULT_TILE_SIZE,
        render: Renderer,
    ): MaskTileSurface? {
        require(width > 0 && height > 0)
        val inside = inside(seeds, width, height)
        if (inside.isEmpty() || workingBytes(width, height) > BUDGET_BYTES) return null
        val differences = Differences(width, height, target(width, inside, targetColor, render) ?: return null)
        BandReader(differences, render).use { reader -> while (!differences.complete) if (!reader.next()) return null }
        return coverage(differences, inside, tolerance, antiAlias, connectedOnly, underLinePixels, tileSize = tileSize)
    }

    /** The seeds inside a [width] × [height] page. */
    fun inside(seeds: List<Long>, width: Int, height: Int): List<Long> =
        seeds.filter { x(it) in 0 until width && y(it) in 0 until height }

    /** The fill on gathered [differences]; reads no view state, so it may run on a worker. */
    fun coverage(differences: Differences, seeds: List<Long>, tolerance: Int, antiAlias: Boolean, connectedOnly: Boolean = true,
                 /** How far the area runs on under the pixels it cannot fill (see [BucketRegion.Options.underLinePixels]). */
                 underLinePixels: Int = 0,
                 /** How far the area runs into partly covered pixels (see [BucketRegion.Options.tipPixels]). */
                 tipPixels: Int = 0,
                 /** Tile size of the mask; a selection's is [MaskTileSurface.SELECTION_TILE_SIZE]. */
                 tileSize: Int = MaskTileSurface.DEFAULT_TILE_SIZE): MaskTileSurface? {
        check(differences.complete) { "the page is not fully read" }
        val width = differences.width; val height = differences.height
        val inside = inside(seeds, width, height)
        if (inside.isEmpty()) return null
        val limit = tolerance.coerceIn(0, 255)
        val values = differences.values
        val covered = LongArray(bitWords(width, height))
        val area = Flood(width, height, values, limit, covered)
        if (connectedOnly) inside.forEach { area.from(x(it), y(it)) }
        else if (inside.any { values.get(x(it), y(it)) <= limit }) area.everything()
        if (area.isEmpty) return null
        if (tipPixels > 0) {
            val tip = BucketRegion.tipLimit(differences.target, limit)
            growInto(width, height, covered, area, tipPixels) { values[it] in limit + 1..tip }
        }
        if (underLinePixels > 0) growInto(width, height, covered, area, underLinePixels) { values[it] > limit }
        return write(width, height, area, covered, values.takeIf { antiAlias && connectedOnly }, limit, tileSize)
    }

    /** Grows [covered] [steps] steps into the pixels [line] allows only, as [MaskGrowth.grow] does with its allowed set. */
    private inline fun growInto(width: Int, height: Int, covered: LongArray, area: Flood, steps: Int, line: (Int) -> Boolean) {
        var frontier = IntList(1024)
        for (y in area.top..area.bottom) for (x in area.left..area.right) {
            val index = y * width + x
            if (!covered.bit(index)) continue
            if ((x > 0 && line(index - 1)) || (x < width - 1 && line(index + 1)) ||
                (y > 0 && line(index - width)) || (y < height - 1 && line(index + width)) ||
                (x > 0 && y > 0 && line(index - width - 1)) || (x < width - 1 && y > 0 && line(index - width + 1)) ||
                (x > 0 && y < height - 1 && line(index + width - 1)) || (x < width - 1 && y < height - 1 && line(index + width + 1))) frontier.add(index)
        }
        var step = 1
        while (step <= steps && frontier.size > 0) {
            val diagonal = step % 2 == 0
            val next = IntList(frontier.size * 2)
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                val x = index % width; val y = index / width
                for (dy in -1..1) for (dx in -1..1) {
                    if ((dx == 0 && dy == 0) || (!diagonal && dx != 0 && dy != 0)) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                    val neighbour = ny * width + nx
                    if (covered.bit(neighbour) || !line(neighbour)) continue
                    covered.setBit(neighbour)
                    next.add(neighbour)
                    if (nx < area.left) area.left = nx; if (nx > area.right) area.right = nx
                    if (ny < area.top) area.top = ny; if (ny > area.bottom) area.bottom = ny
                }
            }
            frontier = if (diagonal) next else next.also { it.addAll(frontier) }
            step += 1
        }
    }

    fun seed(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)
    private fun x(seed: Long) = (seed ushr 32).toInt()
    private fun y(seed: Long) = seed.toInt()

    private fun bitWords(width: Int, height: Int) = ((width.toLong() * height + 63) / 64).toInt()
    private fun LongArray.setBit(index: Int) { this[index ushr 6] = this[index ushr 6] or (1L shl index) }
    private fun LongArray.bit(index: Int) = this[index ushr 6] and (1L shl index) != 0L

    /** Scanline flood on page differences; [covered] gathers every area reached. */
    private class Flood(val width: Int, val height: Int, val values: DifferenceTiles, val limit: Int, val covered: LongArray) {
        var left = width; var top = height; var right = -1; var bottom = -1
        val isEmpty: Boolean get() = right < left
        private var stack = IntArray(1024)
        private var size = 0

        private fun fillable(index: Int) = values[index] <= limit
        private fun open(index: Int) = fillable(index) && !covered.bit(index)

        private fun push(index: Int) {
            if (size == stack.size) stack = stack.copyOf(size * 2)
            stack[size++] = index
        }

        /** Every fillable pixel, connected or not. */
        fun everything() {
            for (y in 0 until height) {
                val row = y * width
                var first = -1; var last = -1
                for (x in 0 until width) if (values.get(x, y) <= limit) { covered.setBit(row + x); if (first < 0) first = x; last = x }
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

    private fun write(width: Int, height: Int, area: Flood, covered: LongArray, values: DifferenceTiles?, limit: Int, tileSize: Int): MaskTileSurface {
        val surface = MaskTileSurface(width, height, tileSize)
        // The soft rim reaches one pixel beyond the covered pixels.
        val rim = if (values == null) 0 else 1
        val left = (area.left - rim).coerceAtLeast(0); val right = (area.right + rim).coerceAtMost(width - 1)
        val top = (area.top - rim).coerceAtLeast(0); val bottom = (area.bottom + rim).coerceAtMost(height - 1)
        val outWidth = right - left + 1
        surface.beginWrite("page fill").use { write ->
            var bandTop = top
            while (bandTop <= bottom) {
                val rows = minOf(BAND_ROWS, bottom - bandTop + 1)
                val alpha = ByteArray(outWidth * rows)
                for (ry in 0 until rows) {
                    val y = bandTop + ry
                    for (x in left..right) {
                        val value = if (covered.bit(y * width + x)) 255
                            else if (values != null) rimAlpha(values, width, height, x, y, covered, limit) else 0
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
    private fun rimAlpha(values: DifferenceTiles, width: Int, height: Int, x: Int, y: Int, covered: LongArray, limit: Int): Int {
        val difference = values.get(x, y)
        if (difference <= limit || difference >= 255) return 0
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val ix = x + dx; val iy = y + dy; val ox = x - dx; val oy = y - dy
            if (ix !in 0 until width || iy !in 0 until height || ox !in 0 until width || oy !in 0 until height) continue
            if (!covered.bit(iy * width + ix)) continue
            if (values.get(ox, oy) >= difference + 32)
                return 255 * (255 - difference) / (255 - limit)
        }
        return 0
    }
}
