package app.inkloom.engine.v5.fill

/**
 * Clip Studio Paint's Contour line paint (Freeform gradient): inside an area closed by a drawn line,
 * shades smoothly from each contour line to the next one in, in those lines' own colours. Each pixel
 * blends the colour of the line just outside it into the colour of the nearest line inside it, by how
 * far it is from each; the innermost areas keep their line's colour. Pure code on unpremultiplied ARGB.
 */
object ContourLinePaint {
    /** The colours to paint ([colors], 0 where nothing is painted) inside [left]..[right], [top]..[bottom]. */
    class Result(val colors: IntArray, val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int)

    /**
     * The shading for the closed area around ([seedX], [seedY]) of [reference] as [options] set it. Null
     * when the touch is on a line, or its area reaches the edge and the edge is not a contour.
     */
    fun paint(reference: IntArray, width: Int, height: Int, seedX: Int, seedY: Int,
              options: ContourPaintOptions = ContourPaintOptions()): Result? {
        require(width > 0 && height > 0 && reference.size == width * height) { "buffer does not match $width x $height" }
        if (seedX !in 0 until width || seedY !in 0 until height) return null
        val count = width * height
        val seed = seedY * width + seedX
        val passable = { pixel: Int -> !options.blackAsContour && isBlack(pixel) }
        // Lines are pixels further than the tolerance from the transparent areas between them.
        val limit = (options.tolerance.coerceIn(0f, 1f) * 255f).toInt()
        val line = BooleanArray(count) { !passable(reference[it]) && difference(reference[it], 0) > limit }
        if (line[seed]) return null
        // Areas between lines, and the lines themselves, each labelled; the area reaching the edge is outside.
        val area = IntArray(count) { -1 }
        val areas = labelAreas(line, width, height, options.closeGapPixels, area)
        if (area[seed] < 0) return null
        val lineId = IntArray(count) { -1 }
        val lines = label(line, width, height, lineId, diagonal = true)
        val outsideAreas = BooleanArray(areas)
        for (x in 0 until width) { mark(area[x], outsideAreas); mark(area[count - width + x], outsideAreas) }
        for (y in 0 until height) { mark(area[y * width], outsideAreas); mark(area[y * width + width - 1], outsideAreas) }
        val start = area[seed]
        if (outsideAreas[start] && !options.transparentAsContour) return null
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
        else outerLines[start] += touchedBy[start].filter { id -> touching[id].any { outsideAreas[it] } }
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
        val colours = lineColours(reference, lineId, lines) + 0 // the edge: transparent
        // Distances from each area's outer lines, and from its inner lines with the nearest one's id.
        val outerDistance = IntArray(count) { Int.MAX_VALUE }
        val outerFrom = IntArray(count) { -1 }
        val innerDistance = IntArray(count) { Int.MAX_VALUE }
        val innerFrom = IntArray(count) { -1 }
        val edgeSource = if (options.transparentAsContour) edge else -1
        spread(area, depth, lineId, width, height, outerDistance, outerFrom, edgeSource) { a, id -> id in outerLines[a] }
        spread(area, depth, lineId, width, height, innerDistance, innerFrom, -1) { a, id -> id !in outerLines[a] }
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
        if (right < left) return null
        return Result(colors, width, height, left, top, right, bottom)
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

    private fun isBlack(pixel: Int): Boolean = (pixel ushr 24) >= 128 &&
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
                              distance: IntArray, from: IntArray, edge: Int, source: (Int, Int) -> Boolean) {
        val count = area.size
        var frontier = IntList(1024)
        for (index in 0 until count) {
            val a = area[index]
            if (a < 0 || depth[a] < 0) continue
            neighbours(index, width, height, diagonal = true) { other ->
                val id = lineId[other]
                if (id >= 0 && source(a, id) && distance[index] > 1) { distance[index] = 1; from[index] = id }
            }
            if (edge >= 0 && source(a, edge) && distance[index] > 1 && onBorder(index, width, height)) { distance[index] = 1; from[index] = edge }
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

    private fun onBorder(index: Int, width: Int, height: Int): Boolean {
        val x = index % width; val y = index / width
        return x == 0 || y == 0 || x == width - 1 || y == height - 1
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
