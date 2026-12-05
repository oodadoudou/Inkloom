package app.inkloom.document

/**
 * CSP's Paint unfilled area: of the area the pen traced, only the pixels nothing is painted on yet
 * are filled, grown [growPixels] under the colour around them (inside the traced area) so no white
 * seam is left. Pure code on ARGB.
 */
object UnfilledArea {
    /**
     * [traced]: coverage of the pen's stroke, [width] × [height]; [reference]: the referred drawing
     * over the same pixels. With [closeGapPixels] (CSP's Close gap), gaps in the lines up to that
     * wide (and, as in CSP, narrow spaces between lines) are not filled. Returns the coverage to fill.
     */
    fun coverage(traced: IntArray, reference: IntArray, width: Int, height: Int, tolerance: Float, growPixels: Int, closeGapPixels: Int = 0): IntArray {
        require(traced.size == width * height && reference.size == traced.size)
        val limit = (tolerance.coerceIn(0f, 1f) * 255f).toInt()
        val inside = BooleanArray(traced.size) { (traced[it] ushr 24) > 0 }
        val line = BooleanArray(traced.size) { (reference[it] ushr 24) > limit }
        val gap = gaps(line, width, height, closeGapPixels.coerceIn(0, MAX_GAP))
        var kept = BooleanArray(traced.size) { inside[it] && !line[it] && !gap[it] }
        // The growth reaches under the drawing but not into a gap.
        val reachable = BooleanArray(traced.size) { inside[it] && !gap[it] }
        repeat(growPixels.coerceIn(0, MAX_GROW)) {
            val next = kept.copyOf()
            for (y in 0 until height) for (x in 0 until width) {
                val at = y * width + x
                if (kept[at] || !reachable[at]) continue
                if ((x > 0 && kept[at - 1]) || (x < width - 1 && kept[at + 1]) || (y > 0 && kept[at - width]) || (y < height - 1 && kept[at + width])) next[at] = true
            }
            kept = next
        }
        return IntArray(traced.size) { if (kept[it]) traced[it] else 0 }
    }

    /**
     * The pixels off [line] that have line on both sides along a row, column or diagonal, at most
     * [size] pixels of space between: the gaps Close gap closes.
     */
    internal fun gaps(line: BooleanArray, width: Int, height: Int, size: Int): BooleanArray {
        if (size <= 0) return BooleanArray(line.size)
        fun reach(x: Int, y: Int, dx: Int, dy: Int): Int {
            for (k in 1..size) {
                val nx = x + dx * k; val ny = y + dy * k
                if (nx !in 0 until width || ny !in 0 until height) return Int.MAX_VALUE
                if (line[ny * width + nx]) return k
            }
            return Int.MAX_VALUE
        }
        return BooleanArray(line.size) { at ->
            if (line[at]) false else {
                val x = at % width; val y = at / width
                DIRECTIONS.any { (dx, dy) ->
                    val a = reach(x, y, dx, dy); val b = if (a == Int.MAX_VALUE) a else reach(x, y, -dx, -dy)
                    b != Int.MAX_VALUE && a + b - 1 <= size
                }
            }
        }
    }

    private val DIRECTIONS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)

    private const val MAX_GROW = 16
    private const val MAX_GAP = 64
}
