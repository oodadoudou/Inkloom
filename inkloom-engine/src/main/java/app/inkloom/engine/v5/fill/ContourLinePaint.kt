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
     * The shading for the closed area around ([seedX], [seedY]) of [reference], whose lines are pixels
     * at least [lineAlpha] opaque. Null when the touch is on a line or its area reaches the edge.
     */
    fun paint(reference: IntArray, width: Int, height: Int, seedX: Int, seedY: Int, lineAlpha: Int = 128): Result? {
        require(width > 0 && height > 0 && reference.size == width * height) { "buffer does not match $width x $height" }
        if (seedX !in 0 until width || seedY !in 0 until height) return null
        val count = width * height
        val line = BooleanArray(count) { (reference[it] ushr 24) >= lineAlpha }
        val seed = seedY * width + seedX
        if (line[seed]) return null
        // Areas between lines, and the lines themselves, each labelled; the area reaching the edge is outside.
        val area = IntArray(count) { -1 }
        val areas = label(BooleanArray(count) { !line[it] }, width, height, area, diagonal = false)
        val lineId = IntArray(count) { -1 }
        val lines = label(line, width, height, lineId, diagonal = true)
        val outsideAreas = BooleanArray(areas)
        for (x in 0 until width) { mark(area[x], outsideAreas); mark(area[count - width + x], outsideAreas) }
        for (y in 0 until height) { mark(area[y * width], outsideAreas); mark(area[y * width + width - 1], outsideAreas) }
        if (outsideAreas[area[seed]]) return null
        // Which areas each line touches.
        val touching = Array(lines) { linkedSetOf<Int>() }
        for (index in 0 until count) {
            val id = lineId[index]
            if (id < 0) continue
            neighbours(index, width, height, diagonal = true) { other -> area[other].takeIf { it >= 0 }?.let { touching[id] += it } }
        }
        val touchedBy = Array(areas) { linkedSetOf<Int>() }
        touching.forEachIndexed { id, set -> set.forEach { touchedBy[it] += id } }
        // Walk inward from the touched area: each line crossed leads one level in.
        val depth = IntArray(areas) { -1 }
        val outerLines = Array(areas) { mutableSetOf<Int>() }
        val start = area[seed]
        depth[start] = 0
        outerLines[start] += touchedBy[start].filter { id -> touching[id].any { outsideAreas[it] } }
        if (outerLines[start].isEmpty()) outerLines[start] += touchedBy[start]
        val queue = ArrayDeque(listOf(start))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (id in touchedBy[current]) {
                if (id in outerLines[current]) continue
                for (next in touching[id]) if (depth[next] < 0 && !outsideAreas[next]) {
                    depth[next] = depth[current] + 1
                    outerLines[next] += id
                    queue.addLast(next)
                }
            }
        }
        val colours = lineColours(reference, lineId, lines)
        // Distances from each area's outer lines, and from its inner lines with the nearest one's id.
        val outerDistance = IntArray(count) { Int.MAX_VALUE }
        val outerFrom = IntArray(count) { -1 }
        val innerDistance = IntArray(count) { Int.MAX_VALUE }
        val innerFrom = IntArray(count) { -1 }
        spread(area, depth, lineId, width, height, outerDistance, outerFrom) { a, id -> id in outerLines[a] }
        spread(area, depth, lineId, width, height, innerDistance, innerFrom) { a, id -> id !in outerLines[a] }
        val colors = IntArray(count)
        var left = width; var top = height; var right = -1; var bottom = -1
        for (index in 0 until count) {
            val a = area[index]
            if (a < 0 || depth[a] < 0 || outerFrom[index] < 0) continue
            val outer = colours[outerFrom[index]]
            val colour = if (innerFrom[index] < 0) outer else {
                val t = outerDistance[index].toFloat() / (outerDistance[index] + innerDistance[index])
                lerp(outer, colours[innerFrom[index]], t)
            }
            colors[index] = colour
            val x = index % width; val y = index / width
            if (x < left) left = x; if (x > right) right = x
            if (y < top) top = y; if (y > bottom) bottom = y
        }
        if (right < left) return null
        return Result(colors, width, height, left, top, right, bottom)
    }

    private fun mark(id: Int, set: BooleanArray) { if (id >= 0) set[id] = true }

    /** Breadth-first distance inside each reached area from the line pixels [source] picks for it. */
    private inline fun spread(area: IntArray, depth: IntArray, lineId: IntArray, width: Int, height: Int,
                              distance: IntArray, from: IntArray, source: (Int, Int) -> Boolean) {
        val count = area.size
        var frontier = IntList(1024)
        for (index in 0 until count) {
            val a = area[index]
            if (a < 0 || depth[a] < 0) continue
            neighbours(index, width, height, diagonal = true) { other ->
                val id = lineId[other]
                if (id >= 0 && source(a, id) && distance[index] > 1) { distance[index] = 1; from[index] = id }
            }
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

    internal fun lerp(from: Int, to: Int, t: Float): Int {
        val clamped = t.coerceIn(0f, 1f)
        fun channel(shift: Int) = (((from shr shift) and 0xff) + (((to shr shift) and 0xff) - ((from shr shift) and 0xff)) * clamped + .5f).toInt()
        return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
