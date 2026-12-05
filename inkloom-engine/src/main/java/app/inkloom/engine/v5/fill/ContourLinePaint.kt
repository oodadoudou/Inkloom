package app.inkloom.engine.v5.fill

/**
 * Clip Studio Paint's Contour line paint (Freeform gradient): inside an area closed by a drawn line,
 * shades smoothly from each contour line to the next one in, in those lines' own colours. Each pixel
 * blends the colour of the line just outside it into the colour of the nearest line inside it, by how
 * far it is from each; the innermost areas keep their line's colour. Pure code on unpremultiplied ARGB.
 */
object ContourLinePaint {
    /**
     * The colours to paint ([colors], [width] × [height], 0 where nothing is painted), a crop of a
     * [pageWidth] × [pageHeight] page at ([originX], [originY]); the painted pixels lie inside
     * [left]..[right], [top]..[bottom] in page pixels.
     */
    class Result(val colors: IntArray, val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int,
                 val originX: Int = 0, val originY: Int = 0, val pageWidth: Int = width, val pageHeight: Int = height)

    /** A line crossing a crop's edge, as the whole page has it: its colour, whether it touches the outside, its bounds. */
    class PageLine(val colour: Int, val touchesOutside: Boolean, val left: Int, val top: Int, val right: Int, val bottom: Int)

    /**
     * Where a crop lies on its page, and what only the whole page knows: which pixels belong to areas
     * reaching the page's edge ([outside], by page index) and the lines crossing the crop's edge
     * ([pageLine], by the page index of one of their pixels on it). [margin]: how close to the crop's
     * edge the painted areas may come before the crop is too small to be sure of them.
     */
    class Frame(val originX: Int, val originY: Int, val pageWidth: Int, val pageHeight: Int, val margin: Int,
                val outside: (Int) -> Boolean, val pageLine: (Int) -> PageLine?)

    /** What a framed paint found: the shading, nothing to paint, or that it needs the crop to cover [left]..[right], [top]..[bottom]. */
    sealed interface Framed {
        class Painted(val result: Result) : Framed
        object Nothing : Framed
        class Larger(val left: Int, val top: Int, val right: Int, val bottom: Int) : Framed
    }

    /**
     * The shading for the closed area around ([seedX], [seedY]) of [reference] as [options] set it. Null
     * when the touch is on a line, or its area reaches the edge and the edge is not a contour.
     */
    fun paint(reference: IntArray, width: Int, height: Int, seedX: Int, seedY: Int,
              options: ContourPaintOptions = ContourPaintOptions()): Result? =
        (compute(reference, width, height, seedX, seedY, options, null) as? Framed.Painted)?.result

    /**
     * [paint] on a crop of a larger page that [frame] places: the result is in the crop's pixels with
     * its page bounds, or [Framed.Larger] when the areas reached come too near the crop's edge.
     */
    fun paintCrop(reference: IntArray, width: Int, height: Int, seedX: Int, seedY: Int,
                  options: ContourPaintOptions, frame: Frame): Framed =
        compute(reference, width, height, seedX, seedY, options, frame)

    /** Whether the pixel is a line: further than the tolerance from transparency, black passed over unless it is a contour. */
    internal fun isLine(pixel: Int, options: ContourPaintOptions): Boolean =
        !(!options.blackAsContour && isBlack(pixel)) && difference(pixel, 0) > (options.tolerance.coerceIn(0f, 1f) * 255f).toInt()

    private fun compute(reference: IntArray, width: Int, height: Int, seedX: Int, seedY: Int,
                        options: ContourPaintOptions, frame: Frame?): Framed {
        require(width > 0 && height > 0 && reference.size == width * height) { "buffer does not match $width x $height" }
        if (seedX !in 0 until width || seedY !in 0 until height) return Framed.Nothing
        val count = width * height
        val seed = seedY * width + seedX
        // Lines are pixels further than the tolerance from the transparent areas between them.
        val line = BooleanArray(count) { isLine(reference[it], options) }
        if (line[seed]) return Framed.Nothing
        // Areas between lines, and the lines themselves, each labelled; the area reaching the edge is outside.
        val area = IntArray(count) { -1 }
        val areas = labelAreas(line, width, height, options.closeGapPixels, area)
        if (area[seed] < 0) return Framed.Nothing
        val lineId = IntArray(count) { -1 }
        val lines = label(line, width, height, lineId, diagonal = true)
        val outsideAreas = BooleanArray(areas)
        val originX = frame?.originX ?: 0; val originY = frame?.originY ?: 0
        val pageWidth = frame?.pageWidth ?: width; val pageHeight = frame?.pageHeight ?: height
        fun pageIndex(index: Int) = (originY + index / width) * pageWidth + originX + index % width
        if (frame == null) {
            for (x in 0 until width) { mark(area[x], outsideAreas); mark(area[count - width + x], outsideAreas) }
            for (y in 0 until height) { mark(area[y * width], outsideAreas); mark(area[y * width + width - 1], outsideAreas) }
        } else for (index in 0 until count) if (area[index] >= 0 && frame.outside(pageIndex(index))) outsideAreas[area[index]] = true
        // Lines running on past the crop's edge, as the whole page has them.
        val pageLines = arrayOfNulls<PageLine>(lines)
        if (frame != null) for (index in 0 until count) {
            val id = lineId[index]
            if (id < 0 || pageLines[id] != null) continue
            val x = index % width; val y = index / width
            val cut = (x == 0 && originX > 0) || (y == 0 && originY > 0) ||
                (x == width - 1 && originX + width < pageWidth) || (y == height - 1 && originY + height < pageHeight)
            if (cut) pageLines[id] = frame.pageLine(pageIndex(index))
        }
        val start = area[seed]
        if (outsideAreas[start] && !options.transparentAsContour) return Framed.Nothing
        // The canvas edge as one more contour, transparent, touching every outside area.
        val edge = lines
        val touching = Array(lines + 1) { linkedSetOf<Int>() }
        for (index in 0 until count) {
            val id = lineId[index]
            if (id < 0) continue
            neighbours(index, width, height, diagonal = true) { other -> area[other].takeIf { it >= 0 }?.let { touching[id] += it } }
        }
        if (options.transparentAsContour) outsideAreas.forEachIndexed { a, outside -> if (outside) touching[edge] += a }
        val touchedBy = Array(areas) { linkedSetOf<Int>() }
        touching.forEachIndexed { id, set -> set.forEach { touchedBy[it] += id } }
        // Walk inward from the touched area: each line crossed leads one level in.
        val depth = IntArray(areas) { -1 }
        val outerLines = Array(areas) { mutableSetOf<Int>() }
        depth[start] = 0
        if (outsideAreas[start]) outerLines[start] += edge
        else outerLines[start] += touchedBy[start].filter { id -> id != edge && (pageLines[id]?.touchesOutside ?: touching[id].any { outsideAreas[it] }) }
        if (outerLines[start].isEmpty()) outerLines[start] += touchedBy[start]
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (id in touchedBy[current]) {
                if (id in outerLines[current] || id == edge) continue
                for (next in touching[id]) if (depth[next] < 0 && !outsideAreas[next]) {
                    depth[next] = depth[current] + 1
                    outerLines[next] += id
                    queue.addLast(next)
                }
            }
        }
        if (frame != null) cropTooSmall(area, depth, lineId, touchedBy, outerLines, pageLines, edge, width, height, frame)?.let { return it }
        val colours = lineColours(reference, lineId, lines).also { own ->
            pageLines.forEachIndexed { id, pageLine -> if (pageLine != null) own[id] = pageLine.colour }
        } + 0 // the edge: transparent
        // Distances from each area's outer lines, and from its inner lines with the nearest one's id.
        val outerDistance = IntArray(count) { Int.MAX_VALUE }
        val outerFrom = IntArray(count) { -1 }
        val innerDistance = IntArray(count) { Int.MAX_VALUE }
        val innerFrom = IntArray(count) { -1 }
        val edgeSource = if (options.transparentAsContour) edge else -1
        val pageEdge = { index: Int ->
            val x = originX + index % width; val y = originY + index / width
            x == 0 || y == 0 || x == pageWidth - 1 || y == pageHeight - 1
        }
        spread(area, depth, lineId, width, height, outerDistance, outerFrom, edgeSource, pageEdge) { a, id -> id in outerLines[a] }
        spread(area, depth, lineId, width, height, innerDistance, innerFrom, -1, pageEdge) { a, id -> id !in outerLines[a] }
        var colors = IntArray(count)
        for (index in 0 until count) {
            val a = area[index]
            if (a < 0 || depth[a] < 0 || outerFrom[index] < 0) continue
            val outer = colours[outerFrom[index]]
            colors[index] = if (innerFrom[index] < 0) outer else {
                val inner = colours[innerFrom[index]]
                val share = outerDistance[index].toFloat() / (outerDistance[index] + innerDistance[index])
                blend(outer, inner, shaded(options, outer, inner, share))
            }.let { if (it == 0) TRANSPARENT_PAINTED else it }
        }
        colors = ContourAreaEdges.scale(colors, width, height, options.areaScalingPixels)
        if (options.antiAlias) colors = ContourAreaEdges.soften(colors, width, height)
        var left = width; var top = height; var right = -1; var bottom = -1
        for (index in 0 until count) {
            if (colors[index] == 0) continue
            val x = index % width; val y = index / width
            if (x < left) left = x; if (x > right) right = x
            if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (right < left) return Framed.Nothing
        return Framed.Painted(Result(colors, width, height, originX + left, originY + top, originX + right, originY + bottom,
            originX, originY, pageWidth, pageHeight))
    }

    /**
     * Null when the crop holds everything the paint reaches with [Frame.margin] to spare; otherwise
     * the page bounds it must cover: the areas reached, their inner lines, and the whole of any inner
     * line that runs on past the crop's edge.
     */
    private fun cropTooSmall(area: IntArray, depth: IntArray, lineId: IntArray, touchedBy: Array<LinkedHashSet<Int>>,
                             outerLines: Array<MutableSet<Int>>, pageLines: Array<PageLine?>, edge: Int,
                             width: Int, height: Int, frame: Frame): Framed.Larger? {
        val inner = BooleanArray(edge)
        var left = width; var top = height; var right = -1; var bottom = -1
        var pageLeft = Int.MAX_VALUE; var pageTop = Int.MAX_VALUE; var pageRight = -1; var pageBottom = -1
        for (a in depth.indices) if (depth[a] >= 0) for (id in touchedBy[a]) if (id != edge && id !in outerLines[a]) {
            inner[id] = true
            pageLines[id]?.let { pageLeft = minOf(pageLeft, it.left); pageTop = minOf(pageTop, it.top); pageRight = maxOf(pageRight, it.right); pageBottom = maxOf(pageBottom, it.bottom) }
        }
        for (index in area.indices) {
            val a = area[index]; val id = lineId[index]
            if (!((a >= 0 && depth[a] >= 0) || (id >= 0 && inner[id]))) continue
            val x = index % width; val y = index / width
            if (x < left) left = x; if (x > right) right = x
            if (y < top) top = y; if (y > bottom) bottom = y
        }
        val m = frame.margin
        val near = (frame.originX > 0 && left - m < 0) || (frame.originY > 0 && top - m < 0) ||
            (frame.originX + width < frame.pageWidth && right + m >= width) || (frame.originY + height < frame.pageHeight && bottom + m >= height)
        if (!near && pageRight < 0) return null
        return Framed.Larger(minOf(frame.originX + left, pageLeft), minOf(frame.originY + top, pageTop),
            maxOf(frame.originX + right, pageRight), maxOf(frame.originY + bottom, pageBottom))
    }

    /** A painted pixel of no colour at all (the transparent edge itself), told apart from "not painted". */
    private const val TRANSPARENT_PAINTED = 0x00FFFFFF

    /** How much of the inner colour: the graph, then for the shade sub tools leaning to the lighter or darker one. */
    internal fun shaded(options: ContourPaintOptions, outer: Int, inner: Int, share: Float): Float {
        val t = if (options.graph.isEmpty()) share else app.inkloom.document.BrushDynamics.curve(options.graph, share).coerceIn(0f, 1f)
        if (options.shade == ContourShade.CONTOUR) return t
        val innerLighter = luma(inner) >= luma(outer)
        val towardInner = (options.shade == ContourShade.LIGHTEST) == innerLighter
        return if (towardInner) kotlin.math.sqrt(t) else t * t
    }

    private fun luma(c: Int) = (((c shr 16) and 0xff) * 299 + ((c shr 8) and 0xff) * 587 + (c and 0xff) * 114) * (c ushr 24)

    internal fun isBlack(pixel: Int): Boolean = (pixel ushr 24) >= 128 &&
        maxOf((pixel shr 16) and 0xff, (pixel shr 8) and 0xff, pixel and 0xff) <= ContourPaintOptions.BLACK_LEVEL

    /** The largest channel difference of two straight colours, their colour weighted by opacity. */
    internal fun difference(a: Int, b: Int): Int {
        val aa = a ushr 24; val ba = b ushr 24
        fun c(p: Int, alpha: Int, shift: Int) = ((p shr shift) and 0xff) * alpha / 255
        return maxOf(kotlin.math.abs(aa - ba), kotlin.math.abs(c(a, aa, 16) - c(b, ba, 16)),
            kotlin.math.abs(c(a, aa, 8) - c(b, ba, 8)), kotlin.math.abs(c(a, aa, 0) - c(b, ba, 0)))
    }

    /** Areas between [line] pixels; a close gap first widens the lines, then the areas grow back to them. */
    private fun labelAreas(line: BooleanArray, width: Int, height: Int, closeGap: Int, area: IntArray): Int {
        if (closeGap <= 0) return label(BooleanArray(line.size) { !line[it] }, width, height, area, diagonal = false)
        val blocked = line.copyOf().also { MaskGrowth.grow(it, width, height, closeGap) }
        val areas = label(BooleanArray(line.size) { !blocked[it] }, width, height, area, diagonal = false)
        var frontier = IntList(1024)
        for (index in area.indices) if (area[index] >= 0) frontier.add(index)
        while (frontier.size > 0) {
            val next = IntList(frontier.size)
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                neighbours(index, width, height, diagonal = false) { other ->
                    if (!line[other] && area[other] < 0) { area[other] = area[index]; next.add(other) }
                }
            }
            frontier = next
        }
        return areas
    }

    private fun mark(id: Int, set: BooleanArray) { if (id >= 0) set[id] = true }

    /** Breadth-first distance inside each reached area from the line pixels [source] picks for it. */
    private inline fun spread(area: IntArray, depth: IntArray, lineId: IntArray, width: Int, height: Int,
                              distance: IntArray, from: IntArray, edge: Int, onBorder: (Int) -> Boolean, source: (Int, Int) -> Boolean) {
        val count = area.size
        var frontier = IntList(1024)
        for (index in 0 until count) {
            val a = area[index]
            if (a < 0 || depth[a] < 0) continue
            neighbours(index, width, height, diagonal = true) { other ->
                val id = lineId[other]
                if (id >= 0 && source(a, id) && distance[index] > 1) { distance[index] = 1; from[index] = id }
            }
            if (edge >= 0 && source(a, edge) && distance[index] > 1 && onBorder(index)) { distance[index] = 1; from[index] = edge }
            if (from[index] >= 0) frontier.add(index)
        }
        var step = 1
        while (frontier.size > 0) {
            step += 1
            val next = IntList(frontier.size)
            for (at in 0 until frontier.size) {
                val index = frontier[at]
                neighbours(index, width, height, diagonal = true) { other ->
                    if (area[other] == area[index] && distance[other] > step) {
                        distance[other] = step; from[other] = from[index]; next.add(other)
                    }
                }
            }
            frontier = next
        }
    }

    private inline fun neighbours(index: Int, width: Int, height: Int, diagonal: Boolean, visit: (Int) -> Unit) {
        val x = index % width; val y = index / width
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            if (!diagonal && dx != 0 && dy != 0) continue
            val nx = x + dx; val ny = y + dy
            if (nx in 0 until width && ny in 0 until height) visit(ny * width + nx)
        }
    }

    /** Labels the connected [allowed] pixels into [labels]; returns how many groups. */
    private fun label(allowed: BooleanArray, width: Int, height: Int, labels: IntArray, diagonal: Boolean): Int {
        val stack = IntList(1024)
        var next = 0
        for (start in allowed.indices) {
            if (!allowed[start] || labels[start] >= 0) continue
            val id = next++
            labels[start] = id
            stack.clear(); stack.add(start)
            while (stack.size > 0) {
                val index = stack.pop()
                neighbours(index, width, height, diagonal) { other -> if (allowed[other] && labels[other] < 0) { labels[other] = id; stack.add(other) } }
            }
        }
        return next
    }

    /** Each line's colour: its pixels' colours averaged by their opacity, fully opaque. */
    private fun lineColours(reference: IntArray, lineId: IntArray, lines: Int): IntArray {
        val sums = LongArray(lines * 4)
        for (index in reference.indices) {
            val id = lineId[index]
            if (id < 0) continue
            val pixel = reference[index]
            val a = (pixel ushr 24).toLong()
            sums[id * 4] += ((pixel shr 16) and 0xff) * a; sums[id * 4 + 1] += ((pixel shr 8) and 0xff) * a
            sums[id * 4 + 2] += (pixel and 0xff) * a; sums[id * 4 + 3] += a
        }
        return IntArray(lines) { id ->
            val weight = sums[id * 4 + 3]
            if (weight == 0L) 0xFF000000.toInt()
            else (0xFF shl 24) or ((sums[id * 4] / weight).toInt() shl 16) or ((sums[id * 4 + 1] / weight).toInt() shl 8) or (sums[id * 4 + 2] / weight).toInt()
        }
    }

    /** Straight colours mixed by [t], opacity included: a transparent end keeps the other's colour. */
    internal fun blend(from: Int, to: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val fa = (from ushr 24) / 255f; val ta = (to ushr 24) / 255f
        val alpha = fa + (ta - fa) * k
        if (alpha <= 0f) return 0
        fun channel(shift: Int) = ((((from shr shift) and 0xff) * fa * (1 - k) + ((to shr shift) and 0xff) * ta * k) / alpha + .5f).toInt().coerceIn(0, 255)
        return ((alpha * 255f + .5f).toInt() shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    internal fun lerp(from: Int, to: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        fun channel(shift: Int) = (((from shr shift) and 0xff) + (((to shr shift) and 0xff) - ((from shr shift) and 0xff)) * clamped + .5f).toInt()
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
