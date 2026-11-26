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

    /**
     * Inkloom's symmetry on a [width] × [height] pixel picture, centred at ([centerX], [centerY]) as
     * fractions of it. The axes stay square to the picture so every image is a whole pixel; six-way
     * radial symmetry has no whole-pixel form and paints without mirroring. The symmetry ruler
     * ([lines], [rotationOnly]) keeps only the counts that land on whole pixels: 2, 4 or 8 mirrored
     * lines, or 4 turned ones.
     */
    fun mirror(mode: app.inkloom.model.SymmetryMode, centerX: Float, centerY: Float, width: Int, height: Int,
               lines: Int = 6, rotationOnly: Boolean = false): Mirror {
        val symmetry = when (mode) {
            app.inkloom.model.SymmetryMode.LINES -> when {
                rotationOnly && lines == 4 -> Symmetry.RADIAL_4
                !rotationOnly && lines == 2 -> Symmetry.Y
                !rotationOnly && lines == 4 -> Symmetry.BOTH
                !rotationOnly && lines == 8 -> Symmetry.RADIAL_8
                else -> return Mirror.NONE
            }
            app.inkloom.model.SymmetryMode.VERTICAL -> Symmetry.X
            app.inkloom.model.SymmetryMode.HORIZONTAL -> Symmetry.Y
            app.inkloom.model.SymmetryMode.QUADRANT -> Symmetry.BOTH
            app.inkloom.model.SymmetryMode.RADIAL_4 -> Symmetry.RADIAL_4
            app.inkloom.model.SymmetryMode.RADIAL_8 -> Symmetry.RADIAL_8
            app.inkloom.model.SymmetryMode.NONE, app.inkloom.model.SymmetryMode.RADIAL_6 -> return Mirror.NONE
        }
        fun half(fraction: Float, size: Int) = if (fraction.isFinite()) Math.round(fraction.coerceIn(0f, 1f) * 2f * size) else size
        return Mirror.of(symmetry, width, height, half(centerX, width) to half(centerY, height))
    }
}
