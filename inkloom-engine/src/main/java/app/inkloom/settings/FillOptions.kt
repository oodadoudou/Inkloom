package app.inkloom.settings

/** Which pixels a bucket fill treats as the region (CSP Fill > Target color). */
enum class FillTargetMode { TOUCHED_COLOR, TRANSPARENT_ONLY, SPECIFIED_COLOR }

/**
 * CSP's Area scaling > Scaling mode: grow or shrink by a round or square brush, or (growing only)
 * up to the darkest pixels of the line, so the fill ends under its middle.
 */
enum class FillExpansionShape { ROUND, RECTANGLE, DARKEST }
