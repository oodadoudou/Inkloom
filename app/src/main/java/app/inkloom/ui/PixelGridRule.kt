package app.inkloom.ui

/** When a pixel-art page shows its pixel grid. */
internal object PixelGridRule {
    /** Each pixel at least this many screen pixels across before the grid shows; smaller, it would only grey the picture. */
    const val MINIMUM_CELL_PX = 6f

    fun visible(cellScreenPx: Float): Boolean = cellScreenPx.isFinite() && cellScreenPx >= MINIMUM_CELL_PX
}
