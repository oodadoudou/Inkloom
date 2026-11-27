package app.inkloom.settings

/** The brush pop-up's remembered size (dp) and the share of it the brush list takes. */
object BrushPopupSettings {
    const val DEFAULT_WIDTH_DP = 600f
    const val DEFAULT_HEIGHT_DP = 520f
    const val DEFAULT_SPLIT = .5f
    val widthRange = 240f..1400f
    val heightRange = 240f..1400f
    val splitRange = .25f..0.75f

    fun width(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(widthRange) ?: DEFAULT_WIDTH_DP
    fun height(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(heightRange) ?: DEFAULT_HEIGHT_DP
    fun split(value: Float): Float = value.takeIf(Float::isFinite)?.coerceIn(splitRange) ?: DEFAULT_SPLIT
}
