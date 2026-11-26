package app.inkloom.pixel

/**
 * A brush made from a selection: the selected pixels, cut to their bounds. Painted with its own
 * colours or, as a shape only, in the current colour.
 */
class BrushPattern(val width: Int, val height: Int, val pixels: IntArray) {
    /** Offsets from the brush centre of every painted pixel, with its colour. */
    val cells: List<Triple<Int, Int, Int>> = buildList {
        val cx = (width - 1) / 2; val cy = (height - 1) / 2
        for (y in 0 until height) for (x in 0 until width) {
            val p = pixels[y * width + x]
            if (p ushr 24 != 0) add(Triple(x - cx, y - cy, p))
        }
    }

    companion object {
        const val MAX_SIDE = 64
    }
}
