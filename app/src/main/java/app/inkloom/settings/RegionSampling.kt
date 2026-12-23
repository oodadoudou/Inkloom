package app.inkloom.settings

/**
 * The ways the bucket, the magic wand and the lasso's enclosed areas take an area: the transparent
 * area enclosed by lines (the default), the same with the lines read slightly blurred, the connected
 * area of a similar colour, every pixel of a similar colour, or the touched drawing itself.
 */
enum class RegionSampling { ENCLOSED_TRANSPARENT, SOFT_TRANSPARENT, COLOR_RANGE, ALL_COLORS, DRAWN;

    /** Transparency decides, not colour. */
    val byTransparency: Boolean get() = this == ENCLOSED_TRANSPARENT || this == SOFT_TRANSPARENT || this == DRAWN

    companion object {
        /** What the bucket offers. */
        val BUCKET = listOf(ENCLOSED_TRANSPARENT, COLOR_RANGE, ALL_COLORS)
        /** What the lasso's enclosed areas offer: areas, so not every pixel of a colour. */
        val LASSO = listOf(ENCLOSED_TRANSPARENT, SOFT_TRANSPARENT, COLOR_RANGE, DRAWN)

        fun of(enclosed: Boolean, connected: Boolean, soft: Boolean = false, drawn: Boolean = false): RegionSampling = when {
            drawn -> DRAWN
            enclosed -> if (soft) SOFT_TRANSPARENT else ENCLOSED_TRANSPARENT
            else -> if (connected) COLOR_RANGE else ALL_COLORS
        }
    }
}
