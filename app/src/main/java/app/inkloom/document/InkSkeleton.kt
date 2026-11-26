package app.inkloom.document

/**
 * One-pixel skeletons of ink masks (row-major, [width] × [height]) and their walk into
 * polylines of pixel indices. Used by centre-line tracing.
 */
internal object InkSkeleton {
    /** 8-neighbour offsets clockwise from north: N, NE, E, SE, S, SW, W, NW. */
    private val DX = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
    private val DY = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)

    /** Zhang–Suen thinning, then removal of staircase corners, leaving 8-connected one-pixel lines. */
    fun thin(mask: BooleanArray, width: Int, height: Int, cancelled: () -> Boolean = { false }): BooleanArray {
        val out = mask.copyOf()
        val remove = ArrayList<Int>()
        var changed = true
        while (changed) {
            if (cancelled()) return out
            changed = false
            for (pass in 0..1) {
                remove.clear()
                for (y in 0 until height) for (x in 0 until width) {
                    val i = y * width + x
                    if (out[i] && removable(out, width, height, x, y, pass)) remove += i
                }
                remove.forEach { out[it] = false }
                if (remove.isNotEmpty()) changed = true
            }
        }
        for (y in 0 until height) for (x in 0 until width) {
            if (out[y * width + x] && staircase(out, width, height, x, y)) out[y * width + x] = false
        }
        return out
    }

    private fun at(mask: BooleanArray, width: Int, height: Int, x: Int, y: Int) = x in 0 until width && y in 0 until height && mask[y * width + x]

    private fun ring(mask: BooleanArray, width: Int, height: Int, x: Int, y: Int) = BooleanArray(8) { at(mask, width, height, x + DX[it], y + DY[it]) }

    private fun removable(mask: BooleanArray, width: Int, height: Int, x: Int, y: Int, pass: Int): Boolean {
        val p = ring(mask, width, height, x, y)
        val count = p.count { it }
        if (count !in 2..6) return false
        val transitions = (0 until 8).count { !p[it] && p[(it + 1) % 8] }
        if (transitions != 1) return false
        // p[0] N, p[2] E, p[4] S, p[6] W.
        return if (pass == 0) !(p[0] && p[2] && p[4]) && !(p[2] && p[4] && p[6])
        else !(p[0] && p[2] && p[6]) && !(p[0] && p[4] && p[6])
    }

    /** A pixel whose neighbours stay connected without it, on a line's side: a staircase corner. */
    private fun staircase(mask: BooleanArray, width: Int, height: Int, x: Int, y: Int): Boolean {
        val p = ring(mask, width, height, x, y)
        val set = (0 until 8).filter { p[it] }
        if (set.size !in 2..6) return false
        if (!(p[0] && p[2] || p[2] && p[4] || p[4] && p[6] || p[6] && p[0])) return false
        // Flood the ring's set cells through grid adjacency, skipping the centre.
        val reached = BooleanArray(8); reached[set[0]] = true
        var grew = true
        while (grew) {
            grew = false
            for (a in set) if (reached[a]) for (b in set) {
                if (!reached[b] && kotlin.math.abs(DX[a] - DX[b]) <= 1 && kotlin.math.abs(DY[a] - DY[b]) <= 1) { reached[b] = true; grew = true }
            }
        }
        return set.all { reached[it] }
    }

    /** Skeleton neighbours of pixel [i]. */
    fun neighbours(skeleton: BooleanArray, width: Int, height: Int, i: Int): List<Int> {
        val x = i % width; val y = i / width
        return (0 until 8).mapNotNull { k -> if (at(skeleton, width, height, x + DX[k], y + DY[k])) (y + DY[k]) * width + x + DX[k] else null }
    }

    /**
     * Walks the skeleton into polylines (pixel indices) running between ends and junctions;
     * closed loops come back to their first pixel.
     */
    fun walk(skeleton: BooleanArray, width: Int, height: Int): List<IntArray> {
        val degree = IntArray(skeleton.size)
        for (i in skeleton.indices) if (skeleton[i]) degree[i] = neighbours(skeleton, width, height, i).size
        fun node(i: Int) = degree[i] != 2
        val visited = BooleanArray(skeleton.size)
        val paths = ArrayList<IntArray>()
        val pairs = HashSet<Long>()
        fun follow(from: Int, first: Int): IntArray {
            val path = arrayListOf(from)
            var previous = from; var current = first
            while (true) {
                path += current
                if (node(current)) break
                visited[current] = true
                val next = neighbours(skeleton, width, height, current).firstOrNull { it != previous && it != from && (node(it) || !visited[it]) }
                    ?: neighbours(skeleton, width, height, current).firstOrNull { it == from && path.size > 2 }
                    ?: break
                previous = current; current = next
                if (current == from) { path += current; break }
            }
            return path.toIntArray()
        }
        for (i in skeleton.indices) {
            if (!skeleton[i] || !node(i)) continue
            if (degree[i] == 0) { paths += intArrayOf(i); continue }
            neighbours(skeleton, width, height, i).forEach { n ->
                if (node(n)) {
                    if (pairs.add(minOf(i, n).toLong() shl 32 or maxOf(i, n).toLong())) paths += intArrayOf(i, n)
                } else if (!visited[n]) paths += follow(i, n)
            }
        }
        for (i in skeleton.indices) {
            if (!skeleton[i] || visited[i] || node(i)) continue
            visited[i] = true
            val next = neighbours(skeleton, width, height, i).firstOrNull { !visited[it] } ?: continue
            paths += follow(i, next).let { if (it.last() == i) it else it + i }
        }
        return paths
    }

    /**
     * Drops spurs (pieces from a free end to a junction shorter than [spur] pixels), then joins
     * the pieces that meet two at a time where a junction lost its spur.
     */
    fun pruned(paths: List<IntArray>, width: Int, spur: (IntArray) -> Float): List<IntArray> {
        val endCount = HashMap<Int, Int>()
        paths.forEach { path -> if (path.first() != path.last()) { endCount.merge(path.first(), 1, Int::plus); endCount.merge(path.last(), 1, Int::plus) } }
        val kept = paths.filterNot { path ->
            val free = endCount[path.first()] == 1 || endCount[path.last()] == 1
            val junction = (endCount[path.first()] ?: 0) >= 3 || (endCount[path.last()] ?: 0) >= 3
            free && junction && length(path, width) < spur(path)
        }.toMutableList()
        var merged = true
        while (merged) {
            merged = false
            val ends = HashMap<Int, MutableList<Int>>()
            kept.forEachIndexed { k, path -> if (path.first() != path.last()) { ends.getOrPut(path.first()) { mutableListOf() } += k; ends.getOrPut(path.last()) { mutableListOf() } += k } }
            val joint = ends.entries.firstOrNull { (_, at) -> at.size == 2 && at[0] != at[1] } ?: break
            val (a, b) = joint.value.map { kept[it] }
            val p = joint.key
            val head = if (a.last() == p) a else a.reversedArray()
            val tail = if (b.first() == p) b else b.reversedArray()
            val join = head + tail.copyOfRange(1, tail.size)
            joint.value.sortedDescending().forEach { kept.removeAt(it) }
            kept += join
            merged = true
        }
        return kept
    }

    fun length(path: IntArray, width: Int): Float = (1 until path.size).sumOf { k ->
        val dx = path[k] % width - path[k - 1] % width; val dy = path[k] / width - path[k - 1] / width
        kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
    }.toFloat()
}
