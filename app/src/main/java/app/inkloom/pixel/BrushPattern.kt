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

        /** The painted pixels of [pixels] (straight ARGB) where [selected], cut to their bounds; null when none. */
        fun from(pixels: IntArray, width: Int, height: Int, selected: (Int, Int) -> Boolean): BrushPattern? {
            var left = width; var top = height; var right = -1; var bottom = -1
            for (y in 0 until height) for (x in 0 until width) if (selected(x, y) && pixels[y * width + x] ushr 24 != 0) {
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
            }
            if (right < 0) return null
            val w = minOf(MAX_SIDE, right - left + 1); val h = minOf(MAX_SIDE, bottom - top + 1)
            return BrushPattern(w, h, IntArray(w * h) { i -> val x = left + i % w; val y = top + i / w
                if (selected(x, y)) pixels[y * width + x] else 0 })
        }
    }
}
