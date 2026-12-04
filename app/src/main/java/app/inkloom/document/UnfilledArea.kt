package app.inkloom.document

/**
 * CSP's Paint unfilled area: of the area the pen traced, only the pixels nothing is painted on yet
 * are filled, grown [growPixels] under the colour around them (inside the traced area) so no white
 * seam is left. Pure code on ARGB.
 */
object UnfilledArea {
    /**
     * [traced]: coverage of the pen's stroke, [width] × [height]; [reference]: the referred drawing
     * over the same pixels. Returns the coverage to fill.
     */
    fun coverage(traced: IntArray, reference: IntArray, width: Int, height: Int, tolerance: Float, growPixels: Int): IntArray {
        require(traced.size == width * height && reference.size == traced.size)
        val limit = (tolerance.coerceIn(0f, 1f) * 255f).toInt()
        val inside = BooleanArray(traced.size) { (traced[it] ushr 24) > 0 }
        var kept = BooleanArray(traced.size) { inside[it] && (reference[it] ushr 24) <= limit }
        repeat(growPixels.coerceIn(0, MAX_GROW)) {
            val next = kept.copyOf()
            for (y in 0 until height) for (x in 0 until width) {
                val at = y * width + x
                if (kept[at] || !inside[at]) continue
                if ((x > 0 && kept[at - 1]) || (x < width - 1 && kept[at + 1]) || (y > 0 && kept[at - width]) || (y < height - 1 && kept[at + width])) next[at] = true
            }
            kept = next
        }
        return IntArray(traced.size) { if (kept[it]) traced[it] else 0 }
    }

    private const val MAX_GROW = 16
}
