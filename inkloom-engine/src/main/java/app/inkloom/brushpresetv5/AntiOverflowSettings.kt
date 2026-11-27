package app.inkloom.brushpresetv5

import kotlinx.serialization.Serializable

/** Clip Studio Paint's Anti-overflow: the brush stops at the lines of the reference layers. */
@Serializable
data class AntiOverflowSettings(
    /** Do not cross lines of reference layer. */
    val enabled: Boolean = false,
    /** Fill up to vector path: a vector reference layer's line stops paint at its centre. */
    val vectorPath: Boolean = false,
    /** 0..1: how far a colour may differ from where the stroke starts and still be the same area. */
    val colorMargin: Float = .1f,
    val areaScaling: Boolean = false,
    /** Pixels the area grows by (negative shrinks), with [areaScaling] on. */
    val areaScalingPixels: Float = 1f,
    val scalingMode: AntiOverflowScaling = AntiOverflowScaling.ROUND,
) {
    init {
        require(colorMargin.isFinite() && colorMargin in 0f..1f) { "colorMargin must be 0..1" }
        require(areaScalingPixels.isFinite() && areaScalingPixels in -MAX_SCALING..MAX_SCALING) { "areaScalingPixels out of range" }
    }

    companion object {
        const val MAX_SCALING = 64f
    }
}

@Serializable
enum class AntiOverflowScaling { ROUND, RECTANGLE, DARKEST }
