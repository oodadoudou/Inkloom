package app.inkloom.settings

import app.inkloom.document.AdvancedFillTarget
import kotlinx.serialization.Serializable

/**
 * The Auto select and Shrink selection settings beyond AppSettings' own: Anti-aliasing,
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
    /** Magic wand, transparent area: the lines are read slightly blurred, so the area reaches further under them. */
    val softLines: Boolean = false,
    /** Magic wand: the touched drawing (what is not fully transparent) instead of an empty or a coloured area. */
    val drawnArea: Boolean = false,
    /** Fewer tiny misses at the tips where lines draw together. */
    val fewerMisses: Boolean = false,
    /** What is selected already is no edge to a further area; otherwise it bounds it. */
    val ignoreSelected: Boolean = false,
    /** The lassos' own edge smoothing. */
    val lassoAntiAlias: Boolean = true,
    /** The lassos select only the areas lying wholly inside the outline, found as set below. */
    val lassoEnclosed: Boolean = false,
    val lassoSampling: RegionSampling = RegionSampling.ENCLOSED_TRANSPARENT,
    /** 0..255: the most opaque pixel an enclosed transparent area takes. */
    val lassoTransparencyTolerance: Int = 0,
    /** 0..1 of 255: the colour difference within an enclosed area. */
    val lassoColorTolerance: Float = .06f,
    val lassoGapPixels: Float = 0f,
    val lassoExpandPixels: Float = 0f,
    val lassoFewerMisses: Boolean = false,
    val lassoIgnoreSelected: Boolean = false,
) {
    /** The close gap in page pixels: the typed length, or the level's. */
    fun closeGap(level: Int): Float = closeGapPixels ?: app.inkloom.document.WandColorMatch.closeGapPixels(level)
}
