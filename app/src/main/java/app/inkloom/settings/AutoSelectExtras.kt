package app.inkloom.settings

import app.inkloom.document.AdvancedFillTarget
import kotlinx.serialization.Serializable

/**
 * The Auto select and Shrink selection settings CSP has beyond AppSettings' own: Anti-aliasing,
 * Close gap as a length, Fill narrow areas, Area scaling with its Scaling mode and Fill up to
 * vector path for Auto select; Tolerance, Target color, Area scaling and vector path for Shrink
 * selection.
 */
@Serializable
data class AutoSelectExtras(
    val antiAlias: Boolean = true,
    /** Close gap in page pixels; null keeps the Off / Small / Medium / Large level's length. */
    val closeGapPixels: Float? = null,
    val narrowAreas: Boolean = true,
    val areaScalingPixels: Float = 0f,
    val scalingMode: FillExpansionShape = FillExpansionShape.ROUND,
    val vectorPath: Boolean = false,
    val shrinkTolerance: Float = .1f,
    val shrinkTarget: AdvancedFillTarget = AdvancedFillTarget.ALL,
    val shrinkAreaScalingPixels: Float = 0f,
    val shrinkVectorPath: Boolean = false,
) {
    /** The close gap in page pixels: the typed length, or the level's. */
    fun closeGap(level: Int): Float = closeGapPixels ?: app.inkloom.document.WandColorMatch.closeGapPixels(level)
}
