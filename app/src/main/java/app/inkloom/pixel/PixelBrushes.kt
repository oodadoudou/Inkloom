package app.inkloom.pixel

/** How Inkloom's brush settings become a pixel pencil on a pixel-art page. */
object PixelBrushes {
    /** Pixel brushes paint whole pixels, 1 to 32 across. */
    val SIZES = 1..32

    /** The brush size, already in pixels on a pixel-art page, rounded to a whole pixel. */
    fun size(diameter: Float): Int = if (diameter.isFinite()) Math.round(diameter).coerceIn(SIZES.first, SIZES.last) else SIZES.first

    /**
     * A selection of [maskWidth] × [maskHeight] coverage, read as whole pixels of a [width] × [height]
     * picture: a pixel is selected when the selection covers at least half of it at its centre.
     */
    fun selection(width: Int, height: Int, maskWidth: Int, maskHeight: Int, alphaAt: (Int, Int) -> Int): BooleanArray =
        BooleanArray(width * height) { index ->
            val x = index % width; val y = index / width
            val mx = ((x + .5f) * maskWidth / width).toInt().coerceIn(0, maskWidth - 1)
            val my = ((y + .5f) * maskHeight / height).toInt().coerceIn(0, maskHeight - 1)
            alphaAt(mx, my) >= 128
        }
}
