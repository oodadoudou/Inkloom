package app.inkloom.settings

import kotlin.math.roundToInt

/**
 * The user's own one-tap brush sizes, as the Brush Size palette keeps them: add the
 * current size, set a preset to it, remove one. Sorted, distinct, one to [MAX] of them; pixel-art
 * pages keep their own whole-pixel list.
 */
object BrushSizePresets {
    const val MAX = 8
    const val MIN = 1
    val DEFAULT = listOf(3f, 6f, 12f, 24f, 48f)
    val PIXEL_DEFAULT = listOf(1f, 2f, 4f, 8f, 16f)
    private val sizes = app.inkloom.document.BrushSizeLimits.RANGE
    private val pixelSizes = 1f..32f

    fun defaults(pixel: Boolean): List<Float> = if (pixel) PIXEL_DEFAULT else DEFAULT

    /** [value] as the bar shows it: whole pixels on a pixel page, one decimal below 10 px, else whole. */
    fun rounded(value: Float, pixel: Boolean): Float {
        val clamped = value.coerceIn(if (pixel) pixelSizes else sizes)
        return when {
            pixel || clamped >= 10f -> clamped.roundToInt().toFloat()
            else -> (clamped * 10f).roundToInt() / 10f
        }
    }

    /** Whether [size] is shown as [preset]. */
    fun matches(size: Float, preset: Float, pixel: Boolean): Boolean =
        size.isFinite() && rounded(size, pixel) == rounded(preset, pixel)

    fun normalize(values: List<Float>, pixel: Boolean): List<Float> =
        values.filter(Float::isFinite).map { rounded(it, pixel) }.distinct().sorted().take(MAX)
            .ifEmpty { defaults(pixel) }

    fun canAdd(values: List<Float>, size: Float, pixel: Boolean): Boolean =
        size.isFinite() && values.size < MAX && values.none { matches(size, it, pixel) }

    fun add(values: List<Float>, size: Float, pixel: Boolean): List<Float> =
        if (canAdd(values, size, pixel)) normalize(values + size, pixel) else normalize(values, pixel)

    fun canRemove(values: List<Float>): Boolean = values.size > MIN

    fun remove(values: List<Float>, preset: Float, pixel: Boolean): List<Float> =
        if (canRemove(values)) normalize(values.filterNot { matches(it, preset, pixel) }, pixel) else normalize(values, pixel)

    /** [preset] becomes [size]; if [size] is already another preset the two merge. */
    fun replace(values: List<Float>, preset: Float, size: Float, pixel: Boolean): List<Float> =
        if (!size.isFinite()) normalize(values, pixel)
        else normalize(values.map { if (matches(it, preset, pixel)) size else it }, pixel)

    /**
     * [ and ] (Previous / Next brush size): the next smaller or larger preset than [size];
     * null at either end of the list.
     */
    fun step(values: List<Float>, size: Float, up: Boolean, pixel: Boolean): Float? {
        val list = normalize(values, pixel)
        val now = rounded(size, pixel)
        return if (up) list.firstOrNull { it > now } else list.lastOrNull { it < now }
    }

    fun encode(values: List<Float>): String = values.joinToString(",")

    fun decode(text: String?, pixel: Boolean): List<Float> =
        if (text.isNullOrBlank()) defaults(pixel) else normalize(text.split(',').mapNotNull { it.trim().toFloatOrNull() }, pixel)
}
