package app.inkloom.settings

import app.inkloom.document.AdvancedFillTarget
import kotlinx.serialization.Serializable

/**
 * Fill settings kept beside AppSettings' own: Include vector path (FillIncludeVectorCenter)
 * and Enclose and fill's Target color (CloseFillReferColorType).
 */
@Serializable
data class FillExtras(
    val includeVectorPath: Boolean = false,
    val encloseTarget: AdvancedFillTarget = AdvancedFillTarget.ALL,
    /** Paint in the drawing colour is no edge to the bucket: the area goes on through it. */
    val ignoreFilled: Boolean = false,
    /** The bucket looks for its area past the selection's edge; what it paints still stays inside. */
    val detectThroughSelection: Boolean = false,
) {
    companion object {
        /** The fill's area scaling, a pixel more when it fills up to and over the vector path. */
        fun areaScaling(settings: AppSettings): Float {
            val extras = CanvasPreferences.decode(settings.canvasPreferences).fill
            return settings.fillAreaScalingPixels + if (settings.fillVectorCenterLines && extras.includeVectorPath) 1f else 0f
        }
    }
}
