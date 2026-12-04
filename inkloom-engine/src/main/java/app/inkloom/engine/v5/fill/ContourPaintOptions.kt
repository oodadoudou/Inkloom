package app.inkloom.engine.v5.fill

import app.inkloom.document.BrushCurvePoint

/** CSP's Contour line paint sub tools: the plain blend, or one leaning to the lighter or darker colour. */
enum class ContourShade { CONTOUR, LIGHTEST, DARKEST }

/**
 * CSP's Contour line paint settings. [tolerance] is how far (0..1) a pixel may be from transparent
 * before it is a contour line (CSP's 10 %). [closeGapPixels] closes gaps in the lines that
 * narrow; [areaScalingPixels] grows (or shrinks) the painted area; [blackAsContour] makes black lines
 * contours with their own colour (off, they are passed over like the area); [transparentAsContour] lets
 * the area reaching the canvas edge be painted, fading to transparent at the edge. [graph] maps the
 * distance share (0 at the outer line, 1 at the inner one) to how much of the inner colour is used.
 */
data class ContourPaintOptions(
    val tolerance: Float = .1f,
    val closeGapPixels: Int = 0,
    val areaScalingPixels: Int = 0,
    val antiAlias: Boolean = false,
    val blackAsContour: Boolean = false,
    val transparentAsContour: Boolean = false,
    val graph: List<BrushCurvePoint> = emptyList(),
    val shade: ContourShade = ContourShade.CONTOUR,
) {
    companion object {
        /** Opaque pixels at most this bright are black. */
        const val BLACK_LEVEL = 40
    }
}
