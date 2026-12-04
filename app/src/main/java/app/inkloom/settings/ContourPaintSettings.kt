package app.inkloom.settings

import app.inkloom.document.BrushCurvePoint
import app.inkloom.engine.v5.fill.ContourPaintOptions
import app.inkloom.engine.v5.fill.ContourShade
import kotlinx.serialization.Serializable

/**
 * CSP's Contour line paint Tool property. Defaults are CSP's: Close gap on at its first level, Tolerance
 * 10, no Area scaling, no Anti-aliasing, black and transparent not contours, a straight blend graph,
 * referring to all layers.
 */
@Serializable
data class ContourPaintSettings(
    val shade: ContourShade = ContourShade.CONTOUR,
    val closeGapPixels: Float = 4f,
    val tolerance: Float = .1f,
    val areaScalingPixels: Float = 0f,
    val antiAlias: Boolean = false,
    val blackAsContour: Boolean = false,
    val transparentAsContour: Boolean = false,
    val graph: List<BrushCurvePoint> = emptyList(),
    val refer: ReferenceTarget = ReferenceTarget.ALL_VISIBLE,
) {
    /** The engine's options, the pixel values scaled by [toSample] (page pixels to the worked-on copy's). */
    fun options(toSample: Float): ContourPaintOptions = ContourPaintOptions(
        tolerance = tolerance.coerceIn(0f, 1f),
        closeGapPixels = (closeGapPixels * toSample).let { if (closeGapPixels > 0f) it.coerceAtLeast(1f) else 0f }.toInt(),
        areaScalingPixels = (areaScalingPixels * toSample).toInt(),
        antiAlias = antiAlias,
        blackAsContour = blackAsContour,
        transparentAsContour = transparentAsContour,
        graph = graph,
        shade = shade,
    )
}
