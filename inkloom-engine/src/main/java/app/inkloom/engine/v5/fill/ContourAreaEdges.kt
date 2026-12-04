package app.inkloom.engine.v5.fill

/** Contour line paint's Area scaling and Anti-aliasing on its painted colours (0 = not painted). */
internal object ContourAreaEdges {
    /** Grows the painted area by [pixels] (each new pixel takes its painted neighbour's colour), or shrinks it. */
    fun scale(colors: IntArray, width: Int, height: Int, pixels: Int): IntArray {
        if (pixels == 0) return colors
        val painted = BooleanArray(colors.size) { colors[it] != 0 }
        if (pixels > 0) {
            val grown = painted.copyOf().also { MaskGrowth.grow(it, width, height, pixels) }
            val result = colors.copyOf()
            var frontier = IntList(1024)
            for (index in colors.indices) if (painted[index]) frontier.add(index)
            while (frontier.size > 0) {
                val next = IntList(frontier.size)
                for (at in 0 until frontier.size) {
                    val index = frontier[at]
                    around(index, width, height) { other ->
                        if (grown[other] && result[other] == 0) { result[other] = result[index]; next.add(other) }
                    }
                }
                frontier = next
            }
            return result
        }
        val empty = BooleanArray(colors.size) { !painted[it] }.also { MaskGrowth.grow(it, width, height, -pixels) }
        return IntArray(colors.size) { if (empty[it]) 0 else colors[it] }
    }

    /** Halves the opacity of painted pixels at the area's edge, so its outline is not stair-stepped. */
    fun soften(colors: IntArray, width: Int, height: Int): IntArray = IntArray(colors.size) { index ->
        val colour = colors[index]
        if (colour == 0 || (colour ushr 24) == 0) return@IntArray colour
        var edge = false
        around(index, width, height) { other -> if (colors[other] == 0) edge = true }
        if (!edge) colour else (((colour ushr 24) / 2).coerceAtLeast(1) shl 24) or (colour and 0xFFFFFF)
    }

    private inline fun around(index: Int, width: Int, height: Int, visit: (Int) -> Unit) {
        val x = index % width; val y = index / width
        if (x > 0) visit(index - 1)
        if (x < width - 1) visit(index + 1)
        if (y > 0) visit(index - width)
        if (y < height - 1) visit(index + width)
    }
}
