package app.inkloom.settings

import app.inkloom.document.BrushSizeLimits

/**
 * The size bar's multiplier menu: each choice gives the bar a linear range, ×1 covering 1–100.
 * Sizes stay what they are; [shown] falls back to a range that holds the size, so the bar never
 * clamps a brush that is bigger or smaller than the chosen range.
 */
enum class BrushSizeScale(val label: String, start: Float, end: Float) {
    X0_1("×0.1", .1f, 10f),
    X1("×1", 1f, 100f),
    X5("×5", 1f, 500f),
    X10("×10", 10f, 1000f),
    X50("×50", 50f, 5000f);

    /** Never below the smallest brush. */
    val range: ClosedFloatingPointRange<Float> = maxOf(start, BrushSizeLimits.MIN)..end

    companion object {
        /** ×1 when it holds [size], as the bar starts; else the narrowest range that does. */
        fun fitting(size: Float): BrushSizeScale = (listOf(X1) + entries).firstOrNull { size in it.range }
            ?: if (size < X0_1.range.start) X0_1 else X50

        /** The chosen range while it holds [size], else the narrowest that does. */
        fun shown(chosen: BrushSizeScale?, size: Float): BrushSizeScale = chosen?.takeIf { size in it.range } ?: fitting(size)

        /** Choosing a range brings the size into it. */
        fun sizeAfterChoosing(scale: BrushSizeScale, size: Float): Float = size.coerceIn(scale.range.start, scale.range.endInclusive)

        fun decode(name: String?): BrushSizeScale? = entries.firstOrNull { it.name == name }
    }
}
