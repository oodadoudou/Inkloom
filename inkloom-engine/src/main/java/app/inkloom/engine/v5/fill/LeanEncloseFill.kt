package app.inkloom.engine.v5.fill

/**
 * [EncloseFill] on bit planes, with the same result pixel for pixel: a bit a pixel for each plane
 * instead of an Int and several Booleans, so a whole large page fits the working budget.
 */
object LeanEncloseFill {
    /**
     * [line]: the reference's lines; [inside]: the enclosure; [under]: where the fill may spread
     * under lines (inside, with at least the line rule's floor of strength), used when
     * [underLinePixels] > 0. Returns the pixels to fill.
     */
    fun compute(line: BitPlane, inside: BitPlane, under: BitPlane?, closeGapPixels: Int, underLinePixels: Int): BitPlane {
        require(line.width == inside.width && line.height == inside.height)
        val radius = (closeGapPixels.coerceIn(0, EncloseFill.MAX_PIXELS) + 1) / 2
        val closed = if (radius > 0) line.copy().also { BitGrowth.grow(it, radius) } else line
        val fill = enclosedRegions(closed, inside)
        // Gap closing shrank each region away from its lines; grow it back up to the real lines.
        if (radius > 0) BitGrowth.grow(fill, radius) { inside[it] && !line[it] }
        if (underLinePixels > 0 && under != null) BitGrowth.grow(fill, underLinePixels.coerceAtMost(EncloseFill.MAX_PIXELS)) { under[it] }
        return fill
    }

    /** The 4-connected regions of non-[closed] pixels that lie wholly inside the enclosure. */
    private fun enclosedRegions(closed: BitPlane, inside: BitPlane): BitPlane {
        val count = closed.width * closed.height
        val visited = BitPlane(closed.width, closed.height)
        val accepted = BitPlane(closed.width, closed.height)
        val flood = ScanlineFlood(closed)
        for (start in 0 until count) {
            if (closed[start] || visited[start] || !inside[start]) continue
            var whollyInside = true
            flood.run(start, visited) { if (!inside[it]) whollyInside = false }
            if (whollyInside) flood.run(start, accepted) {}
        }
        return accepted
    }

    /** A 4-connected scanline flood over the pixels [closed] leaves open. */
    private class ScanlineFlood(val closed: BitPlane) {
        private val width = closed.width
        private val height = closed.height
        private var stack = IntArray(256)
        private var size = 0

        private fun push(index: Int) {
            if (size == stack.size) stack = stack.copyOf(size * 2)
            stack[size++] = index
        }

        /** Marks in [mark] every open pixel connected to [start], calling [each] once on each. */
        fun run(start: Int, mark: BitPlane, each: (Int) -> Unit) {
            fun open(index: Int) = !closed[index] && !mark[index]
            size = 0
            push(start)
            while (size > 0) {
                val index = stack[--size]
                if (!open(index)) continue
                val y = index / width
                val row = y * width
                var first = index - row
                while (first > 0 && open(row + first - 1)) first--
                var last = index - row
                while (last + 1 < width && open(row + last + 1)) last++
                for (x in first..last) { mark.set(row + x); each(row + x) }
                for (side in 0..1) {
                    val neighbour = if (side == 0) row - width else row + width
                    if (neighbour < 0 || neighbour >= width * height) continue
                    var inRun = false
                    for (x in first..last) {
                        val candidate = open(neighbour + x)
                        if (candidate && !inRun) push(neighbour + x)
                        inRun = candidate
                    }
                }
            }
        }
    }
}
