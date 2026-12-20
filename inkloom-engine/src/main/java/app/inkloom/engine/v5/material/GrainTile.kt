package app.inkloom.engine.v5.material

import kotlin.math.pow

/**
 * How large one repeat of the texture [grain] lies on the page, and the level of its image to sample.
 *
 * With [pixelsPerTexel] above 0 the texture has a size of its own, as .sut sets it: its image's
 * pixels times the scale, whatever the brush size. At 0 it is measured in brush diameters, which
 * [zoom] turns from following the brush size (0) into keeping one size (1).
 */
class GrainTile(grain: BrushTipMask?, diameterPixels: Float, scalePercent: Float, zoom: Float, pixelsPerTexel: Float) {
    val width: Float
    val height: Float
    val level: Int

    init {
        if (grain != null && pixelsPerTexel > 0f) {
            val scale = scalePercent / 100f * pixelsPerTexel
            width = (grain.authoredWidth * scale).coerceAtLeast(1f)
            height = (grain.authoredHeight * scale).coerceAtLeast(1f)
            level = grain.levelForOutput(width, height)
        } else {
            width = (diameterPixels * scalePercent / 100f * (100f / diameterPixels.coerceAtLeast(.1f)).pow(zoom)).coerceAtLeast(1f)
            height = width
            level = 0
        }
    }

    /** One pixel of the texture on the page, at least one page pixel: the step Outline looks for edges with. */
    val edgeStep: Float = (width / (grain?.width ?: 1).coerceAtLeast(1)).coerceAtLeast(1f)
}
