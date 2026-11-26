package app.inkloom.pixel

/** Cutting a sprite sheet (frames in a grid) into frames, ported from 像素. */
object SpriteSheet {
    const val MAX_FRAMES = 256

    /** How many whole [cellW] × [cellH] cells with [gap] pixels between them fit across and down. */
    fun grid(width: Int, height: Int, cellW: Int, cellH: Int, gap: Int): Pair<Int, Int> {
        if (cellW < 1 || cellH < 1 || gap < 0) return 0 to 0
        val columns = if (cellW > width) 0 else (width + gap) / (cellW + gap)
        val rows = if (cellH > height) 0 else (height + gap) / (cellH + gap)
        return columns to rows
    }

    /** The smallest gap (0–4) that fits whole [cellW] × [cellH] cells into the sheet exactly, else 0. */
    fun gap(width: Int, height: Int, cellW: Int, cellH: Int): Int =
        (0..4).firstOrNull { g -> (width + g) % (cellW + g) == 0 && (height + g) % (cellH + g) == 0 } ?: 0

    /** The cells left to right, top to bottom; empty cells at the end are dropped. */
    fun slice(pixels: IntArray, width: Int, height: Int, cellW: Int, cellH: Int, gap: Int = 0): List<IntArray> {
        val (columns, rows) = grid(width, height, cellW, cellH, gap)
        val cells = ArrayList<IntArray>()
        loop@ for (r in 0 until rows) for (c in 0 until columns) {
            if (cells.size == MAX_FRAMES) break@loop
            val left = c * (cellW + gap); val top = r * (cellH + gap)
            cells += IntArray(cellW * cellH).also { cell ->
                for (y in 0 until cellH) System.arraycopy(pixels, (top + y) * width + left, cell, y * cellW, cellW)
            }
        }
        while (cells.size > 1 && cells.last().all { it ushr 24 == 0 }) cells.removeAt(cells.lastIndex)
        return cells
    }
}
