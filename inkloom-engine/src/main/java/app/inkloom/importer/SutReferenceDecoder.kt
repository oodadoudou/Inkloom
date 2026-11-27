package app.inkloom.importer

import app.inkloom.brushpresetv5.AntiOverflowScaling
import app.inkloom.brushpresetv5.AntiOverflowSettings
import app.inkloom.brushpresetv5.EraseSettings
import app.inkloom.brushpresetv5.VectorEraseKind

/**
 * CSP's Anti-overflow and Erase categories as a .sut Variant row stores them.
 *
 * Column names come from real CSP brushes. The codes of FillExpandType and BrushVectorEraserType
 * follow the order CSP's Tool property lists them in (Round, Rectangle, To darkest pixel; Erase
 * touched area, Erase up to intersection, Whole line); no brush yet has shown a value other than
 * the default, so they are read that way until one does.
 */
object SutReferenceDecoder {
    val COLUMNS = listOf(
        "BrushUseReferLayer", "FillReferVectorCenter", "FillColorMargin", "FillUseExpand", "FillExpandLength",
        "FillExpandLengthUnit", "FillExpandType", "BrushEraseAllLayer", "BrushUseVectorEraser", "BrushVectorEraserType",
    )

    /** [value] reads a column, or its default when the file has no such column. */
    fun antiOverflow(value: (String, Float) -> Float): AntiOverflowSettings? {
        val enabled = value("BrushUseReferLayer", 0f) > 0f
        val vectorPath = value("FillReferVectorCenter", 0f) > 0f
        val areaScaling = value("FillUseExpand", 0f) > 0f
        if (!enabled && !vectorPath && !areaScaling) return null
        val length = value("FillExpandLength", 1f)
        val pixels = if (value("FillExpandLengthUnit", 0f).toInt() == SutUnitConverter.MILLIMETERS) length * PIXELS_PER_MILLIMETER else length
        return AntiOverflowSettings(
            enabled = enabled,
            vectorPath = vectorPath,
            colorMargin = (value("FillColorMargin", 10f) / 100f).coerceIn(0f, 1f),
            areaScaling = areaScaling,
            areaScalingPixels = pixels.coerceIn(-AntiOverflowSettings.MAX_SCALING, AntiOverflowSettings.MAX_SCALING),
            scalingMode = when (value("FillExpandType", 0f).toInt()) {
                1 -> AntiOverflowScaling.RECTANGLE
                2 -> AntiOverflowScaling.DARKEST
                else -> AntiOverflowScaling.ROUND
            },
        )
    }

    fun erase(value: (String, Float) -> Float): EraseSettings? {
        val allLayers = value("BrushEraseAllLayer", 0f) > 0f
        val vector = if (value("BrushUseVectorEraser", 0f) <= 0f) null else when (value("BrushVectorEraserType", 0f).toInt()) {
            1 -> VectorEraseKind.UP_TO_INTERSECTION
            2 -> VectorEraseKind.WHOLE_LINE
            else -> VectorEraseKind.TOUCHED_AREA
        }
        return if (!allLayers && vector == null) null else EraseSettings(allLayers, vector)
    }

    private const val PIXELS_PER_MILLIMETER = 3.7795275f
}
