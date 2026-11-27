package app.inkloom.settings

/**
 * The brush pop-up's remembered size (dp) and the share of it the brush list takes. It starts as one
 * column, as CSP docks its Sub Tool palette over Tool property: the list above the brush's settings.
 */
object BrushPopupSettings {
    const val DEFAULT_WIDTH_DP = 340f
    const val DEFAULT_HEIGHT_DP = 640f
    const val DEFAULT_SPLIT = .5f
    val widthRange = 240f..1400f
    val heightRange = 240f..1400f
    val splitRange = .25f..0.75f

    fun width(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(widthRange) ?: DEFAULT_WIDTH_DP
    fun height(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(heightRange) ?: DEFAULT_HEIGHT_DP
    /** The former side-by-side default, never resized by the user, opens as the column. */
    private const val FORMER_WIDTH_DP = 600f
    private const val FORMER_HEIGHT_DP = 520f
    fun stored(width: Float, height: Float): Pair<Float, Float> =
        if (width == FORMER_WIDTH_DP && height == FORMER_HEIGHT_DP) DEFAULT_WIDTH_DP to DEFAULT_HEIGHT_DP else width(width) to height(height)

    fun split(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(splitRange) ?: DEFAULT_SPLIT
}
