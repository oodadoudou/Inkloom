package app.inkloom.engine.v5.fill

/**
 * [ContourLinePaint] in page pixels on a page too large to hold whole: the lines, and which areas
 * reach the page's edge, are worked out for the whole page on bit planes, and only a crop around the
 * touched area is shaded at full size, with the same result pixel for pixel. The crop grows until it
 * holds everything the paint reaches; past the working budget the caller falls back to a coarser copy.
 */
object LeanContourPaint {
    /** Whole page rows [top] until [top] + count, unpremultiplied ARGB, into [into]. */
    fun interface Rows { fun read(top: Int, count: Int, into: IntArray) }

    /** A region of the page, unpremultiplied ARGB, row by row. */
    fun interface Region { fun read(left: Int, top: Int, width: Int, height: Int): IntArray }

    sealed interface Outcome {
        class Painted(val result: ContourLinePaint.Result) : Outcome
        object Nothing : Outcome
        object TooLarge : Outcome
    }

    /** Working memory per crop pixel of [ContourLinePaint]: the reference, its labels, distances and colours. */
    const val CROP_BYTES_PER_PIXEL = 48L
    private const val BAND_PIXELS = 1 shl 20
    private const val MAX_TRIES = 8

    /** Bit planes the page side keeps while the crop is shaded: the lines and the outside areas. */
    fun pageBytes(width: Int, height: Int): Long = 2 * BitPlane.bytes(width, height)

    fun paint(width: Int, height: Int, rows: Rows, region: Region, seedX: Int, seedY: Int,
              options: ContourPaintOptions, budgetBytes: Long): Outcome {
        if (seedX !in 0 until width || seedY !in 0 until height) return Outcome.Nothing
        // The page side peaks at eight planes, while the areas are worked out.
        if (8 * BitPlane.bytes(width, height) > budgetBytes) return Outcome.TooLarge
        val seed = seedY * width + seedX
        val line = linePlane(width, height, rows, options)
        if (line[seed]) return Outcome.Nothing
        val areas = PageAreas.of(line, seed, options.closeGapPixels.coerceAtLeast(0)) ?: return Outcome.Nothing
        if (areas.startOutside && !options.transparentAsContour) return Outcome.Nothing
        val margin = 2 * options.closeGapPixels.coerceAtLeast(0) + options.areaScalingPixels.coerceAtLeast(0) + 3
        val pad = margin + 2
        val box = areas.startBox
        val pageLines = PageLines(line, areas.outside)
        repeat(MAX_TRIES) {
            val left = (box[0] - pad).coerceAtLeast(0); val top = (box[1] - pad).coerceAtLeast(0)
            val right = (box[2] + pad).coerceAtMost(width - 1); val bottom = (box[3] + pad).coerceAtMost(height - 1)
            val cropWidth = right - left + 1; val cropHeight = bottom - top + 1
            val cropBytes = cropWidth.toLong() * cropHeight * CROP_BYTES_PER_PIXEL
            if (cropBytes + pageBytes(width, height) + pageLines.bytes > budgetBytes) return Outcome.TooLarge
            if (!pageLines.cover(left, top, cropWidth, cropHeight, rows, budgetBytes - cropBytes - pageBytes(width, height))) return Outcome.TooLarge
            val reference = region.read(left, top, cropWidth, cropHeight)
            val frame = ContourLinePaint.Frame(left, top, width, height, margin, { areas.outside[it] }, pageLines::at)
            when (val framed = ContourLinePaint.paintCrop(reference, cropWidth, cropHeight, seedX - left, seedY - top, options, frame)) {
                is ContourLinePaint.Framed.Painted -> return Outcome.Painted(framed.result)
                ContourLinePaint.Framed.Nothing -> return Outcome.Nothing
                is ContourLinePaint.Framed.Larger -> {
                    box[0] = minOf(box[0], framed.left); box[1] = minOf(box[1], framed.top)
                    box[2] = maxOf(box[2], framed.right); box[3] = maxOf(box[3], framed.bottom)
                }
            }
        }
        return Outcome.TooLarge
    }

    private fun linePlane(width: Int, height: Int, rows: Rows, options: ContourPaintOptions): BitPlane {
        val plane = BitPlane(width, height)
        val bandRows = (BAND_PIXELS / width).coerceIn(1, height)
        val band = IntArray(bandRows * width)
        var top = 0
        while (top < height) {
            val count = minOf(bandRows, height - top)
            rows.read(top, count, band)
            val base = top * width
            for (at in 0 until count * width) if (ContourLinePaint.isLine(band[at], options)) plane.set(base + at)
            top += count
        }
        return plane
    }

    /**
     * The page's areas as [ContourLinePaint] labels them, kept to what the crop needs: which pixels
     * belong to areas reaching the page's edge, and the bounds of the touched area.
     */
    private class PageAreas(val outside: BitPlane, val startBox: IntArray, val startOutside: Boolean) {
        companion object {
            private const val UP = 0; private const val LEFT = 1; private const val RIGHT = 2; private const val DOWN = 3

            /** Null when the touched pixel belongs to no area (a pocket the closed gaps sealed off). */
            fun of(line: BitPlane, seed: Int, closeGap: Int): PageAreas? {
                val width = line.width; val height = line.height; val count = width * height
                // A close gap widens the lines; the areas between them then grow back up to the real lines.
                val blocked = if (closeGap > 0) line.copy().also { BitGrowth.grow(it, closeGap) } else line
                val regrown = BitPlane(width, height)
                val parentLow = BitPlane(width, height); val parentHigh = BitPlane(width, height)
                if (closeGap > 0) regrow(line, blocked, regrown, parentLow, parentHigh)
                fun labelled(index: Int) = !blocked[index] || regrown[index]
                fun parent(index: Int): Int = when ((if (parentLow[index]) 1 else 0) or (if (parentHigh[index]) 2 else 0)) {
                    UP -> index - width; LEFT -> index - 1; RIGHT -> index + 1; else -> index + width
                }
                fun root(index: Int): Int { var at = index; while (blocked[at]) at = parent(at); return at }
                if (!labelled(seed)) return null
                // Areas holding a pixel of the page's edge are outside; so are the pixels grown back from them.
                val outside = BitPlane(width, height)
                val start = BitPlane(width, height)
                val flood = Flood(width, height) { !blocked[it] }
                fun edge(index: Int) { if (labelled(index)) root(index).let { if (!outside[it]) flood.run(it, outside) } }
                for (x in 0 until width) { edge(x); edge(count - width + x) }
                for (y in 0 until height) { edge(y * width); edge(y * width + width - 1) }
                flood.run(root(seed), start)
                if (closeGap > 0) {
                    val resolved = BitPlane(width, height)
                    for (index in 0 until count) {
                        if (!regrown[index] || resolved[index]) continue
                        var at = index
                        while (blocked[at] && !resolved[at]) at = parent(at)
                        val isOutside = outside[at]; val isStart = start[at]
                        var mark = index
                        while (blocked[mark] && !resolved[mark]) {
                            resolved.set(mark)
                            if (isOutside) outside.set(mark)
                            if (isStart) start.set(mark)
                            mark = parent(mark)
                        }
                    }
                }
                val box = intArrayOf(width, height, -1, -1)
                for (index in 0 until count) if (start[index]) {
                    val x = index % width; val y = index / width
                    if (x < box[0]) box[0] = x; if (x > box[2]) box[2] = x
                    if (y < box[1]) box[1] = y; if (y > box[3]) box[3] = y
                }
                return PageAreas(outside, box, outside[seed])
            }

            /**
             * The areas' growth back to the lines, in [ContourLinePaint]'s order, so each regrown pixel
             * goes to the same area: each pixel keeps the direction of the pixel it grew from.
             */
            private fun regrow(line: BitPlane, blocked: BitPlane, regrown: BitPlane, parentLow: BitPlane, parentHigh: BitPlane) {
                val width = line.width; val height = line.height
                fun claimable(index: Int) = !line[index] && blocked[index] && !regrown[index]
                var frontier = IntList(1024)
                for (index in 0 until width * height) {
                    if (blocked[index]) continue
                    val x = index % width; val y = index / width
                    if ((y > 0 && claimable(index - width)) || (x > 0 && claimable(index - 1)) ||
                        (x < width - 1 && claimable(index + 1)) || (y < height - 1 && claimable(index + width))) frontier.add(index)
                }
                fun claim(other: Int, direction: Int, next: IntList) {
                    if (!claimable(other)) return
                    regrown.set(other)
                    if (direction and 1 != 0) parentLow.set(other)
                    if (direction and 2 != 0) parentHigh.set(other)
                    next.add(other)
                }
                while (frontier.size > 0) {
                    val next = IntList(frontier.size)
                    for (at in 0 until frontier.size) {
                        val index = frontier[at]
                        val x = index % width; val y = index / width
                        // ContourLinePaint's neighbour order: up, left, right, down; each points back the other way.
                        if (y > 0) claim(index - width, DOWN, next)
                        if (x > 0) claim(index - 1, RIGHT, next)
                        if (x < width - 1) claim(index + 1, LEFT, next)
                        if (y < height - 1) claim(index + width, UP, next)
                    }
                    frontier = next
                }
            }
        }
    }

    /** A 4-connected flood over the pixels [open] allows. */
    private class Flood(val width: Int, val height: Int, val open: (Int) -> Boolean) {
        private val stack = IntList(1024)

        fun run(start: Int, mark: BitPlane) {
            stack.clear(); stack.add(start)
            while (stack.size > 0) {
                val index = stack.pop()
                if (mark[index] || !open(index)) continue
                val row = index - index % width
                var first = index - row
                while (first > 0 && !mark[row + first - 1] && open(row + first - 1)) first--
                var last = index - row
                while (last + 1 < width && !mark[row + last + 1] && open(row + last + 1)) last++
                for (x in first..last) mark.set(row + x)
                for (neighbour in intArrayOf(row - width, row + width)) {
                    if (neighbour < 0 || neighbour >= width * height) continue
                    var inRun = false
                    for (x in first..last) {
                        val candidate = !mark[neighbour + x] && open(neighbour + x)
                        if (candidate && !inRun) stack.add(neighbour + x)
                        inRun = candidate
                    }
                }
            }
        }
    }

    /** The lines crossing a crop's edge, each as the whole page has it, one plane apiece. */
    private class PageLines(val line: BitPlane, val outside: BitPlane) {
        private class Entry(val plane: BitPlane, var info: ContourLinePaint.PageLine? = null)
        private val entries = ArrayList<Entry>()
        private val width = line.width
        private val height = line.height

        val bytes: Long get() = entries.size * BitPlane.bytes(width, height)

        fun at(pageIndex: Int): ContourLinePaint.PageLine? = entries.firstOrNull { it.plane[pageIndex] }?.info

        /** Finds every line crossing the crop's inner edges; false when they no longer fit [budget]. */
        fun cover(left: Int, top: Int, cropWidth: Int, cropHeight: Int, rows: Rows, budget: Long): Boolean {
            val fresh = ArrayList<Entry>()
            val bounds = IntArray(4)
            fun visit(x: Int, y: Int): Boolean {
                val index = y * width + x
                if (!line[index] || entries.any { it.plane[index] }) return true
                if (bytes + BitPlane.bytes(width, height) > budget) return false
                val entry = Entry(BitPlane(width, height))
                val touches = flood(index, entry.plane, bounds)
                entry.info = ContourLinePaint.PageLine(0, touches, bounds[0], bounds[1], bounds[2], bounds[3])
                entries += entry; fresh += entry
                return true
            }
            val right = left + cropWidth - 1; val bottom = top + cropHeight - 1
            if (left > 0) for (y in top..bottom) if (!visit(left, y)) return false
            if (right < width - 1) for (y in top..bottom) if (!visit(right, y)) return false
            if (top > 0) for (x in left..right) if (!visit(x, top)) return false
            if (bottom < height - 1) for (x in left..right) if (!visit(x, bottom)) return false
            if (fresh.isNotEmpty()) measure(fresh, rows)
            return true
        }

        /** Marks the 8-connected line through [start]; whether it touches an outside area; its bounds into [bounds]. */
        private fun flood(start: Int, plane: BitPlane, bounds: IntArray): Boolean {
            bounds[0] = width; bounds[1] = height; bounds[2] = -1; bounds[3] = -1
            var touches = false
            val stack = IntList(1024)
            plane.set(start); stack.add(start)
            while (stack.size > 0) {
                val index = stack.pop()
                val x = index % width; val y = index / width
                if (x < bounds[0]) bounds[0] = x; if (x > bounds[2]) bounds[2] = x
                if (y < bounds[1]) bounds[1] = y; if (y > bounds[3]) bounds[3] = y
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx !in 0 until width || ny !in 0 until height) continue
                    val other = ny * width + nx
                    if (!line[other]) { if (outside[other]) touches = true; continue }
                    if (plane[other]) continue
                    plane.set(other); stack.add(other)
                }
            }
            return touches
        }

        /** Each line's colour as [ContourLinePaint] averages it: its pixels by their opacity, fully opaque. */
        private fun measure(fresh: List<Entry>, rows: Rows) {
            val top = fresh.minOf { it.info!!.top }; val bottom = fresh.maxOf { it.info!!.bottom }
            val sums = LongArray(fresh.size * 4)
            val bandRows = (BAND_PIXELS / width).coerceIn(1, bottom - top + 1)
            val band = IntArray(bandRows * width)
            var y = top
            while (y <= bottom) {
                val count = minOf(bandRows, bottom - y + 1)
                rows.read(y, count, band)
                for (at in 0 until count * width) {
                    val index = y * width + at
                    if (!line[index]) continue
                    for (e in fresh.indices) if (fresh[e].plane[index]) {
                        val pixel = band[at]
                        val a = (pixel ushr 24).toLong()
                        sums[e * 4] += ((pixel shr 16) and 0xff) * a; sums[e * 4 + 1] += ((pixel shr 8) and 0xff) * a
                        sums[e * 4 + 2] += (pixel and 0xff) * a; sums[e * 4 + 3] += a
                        break
                    }
                }
                y += count
            }
            fresh.forEachIndexed { e, entry ->
                val weight = sums[e * 4 + 3]
                val colour = if (weight == 0L) 0xFF000000.toInt()
                else (0xFF shl 24) or ((sums[e * 4] / weight).toInt() shl 16) or ((sums[e * 4 + 1] / weight).toInt() shl 8) or (sums[e * 4 + 2] / weight).toInt()
                val info = entry.info!!
                entry.info = ContourLinePaint.PageLine(colour, info.touchesOutside, info.left, info.top, info.right, info.bottom)
            }
        }
    }
}
