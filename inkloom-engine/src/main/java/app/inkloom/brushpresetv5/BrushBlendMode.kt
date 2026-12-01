package app.inkloom.brushpresetv5

import kotlinx.serialization.Serializable

/** CSP sub tool Ink > Blending mode, in CSP's menu order. */
@Serializable
enum class BrushBlendMode {
    NORMAL,
    DARKEN,
    MULTIPLY,
    COLOR_BURN,
    LINEAR_BURN,
    SUBTRACT,
    LIGHTEN,
    SCREEN,
    COLOR_DODGE,
    GLOW_DODGE,
    ADD,
    ADD_GLOW,
    OVERLAY,
    SOFT_LIGHT,
    HARD_LIGHT,
    DIFFERENCE,
    HUE,
    SATURATION,
    COLOR,
    BRIGHTNESS,
    /** Paints only where the layer is transparent, beneath existing pixels. */
    BEHIND,
    /** Removes layer pixels by the stroke's coverage. */
    ERASE,
}

/**
 * CSP watercolor edge. Distances are reference pixels on a 1600 px wide page; opacity and
 * darkness are 0..1. Vivid darkens by deepening colour instead of mixing toward black.
 */
@Serializable
data class WatercolorEdgeSettings(
    val range: Float = 3f,
    val opacity: Float = .2f,
    val darkness: Float = 0f,
    val blur: Float = 0f,
    val vivid: Boolean = false,
    /** CSP's Process after brush stroke: the edge appears once the stroke ends; Blurring width needs it. */
    val afterStroke: Boolean = false,
) {
    init {
        require(range.isFinite() && range in 0f..MAX_DISTANCE && blur.isFinite() && blur in 0f..MAX_DISTANCE)
        require(opacity.isFinite() && opacity in 0f..1f && darkness.isFinite() && darkness in 0f..1f)
    }

    companion object {
        const val MAX_DISTANCE = 400f
    }
}
