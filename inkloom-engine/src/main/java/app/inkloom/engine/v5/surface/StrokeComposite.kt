package app.inkloom.engine.v5.surface

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.brushpresetv5.WatercolorEdgeSettings

/** How a finished stroke's delta reaches its layer: a blending mode and an optional watercolor edge. */
data class StrokeComposite(
    val mode: BrushBlendMode = BrushBlendMode.NORMAL,
    val edge: WatercolorEdge? = null,
) {
    val isPlain: Boolean get() = mode == BrushBlendMode.NORMAL && edge == null

    /** The edge shown while the stroke is drawn: none when it is processed after the stroke. */
    val liveEdge: WatercolorEdge? get() = edge?.takeUnless { it.afterStroke }

    companion object {
        val NORMAL = StrokeComposite()
    }
}

/** Watercolor edge in document pixels; opacity and darkness are 0..1. */
data class WatercolorEdge(
    val rangePixels: Float,
    val blurPixels: Float = 0f,
    val opacity: Float = .2f,
    val darkness: Float = 0f,
    val vivid: Boolean = false,
    /** Drawn once the stroke ends, not while it is drawn (CSP's Process after brush stroke). */
    val afterStroke: Boolean = false,
) {
    init {
        require(rangePixels.isFinite() && rangePixels >= 0f && blurPixels.isFinite() && blurPixels >= 0f)
        require(opacity.isFinite() && opacity in 0f..1f && darkness.isFinite() && darkness in 0f..1f)
    }

    /** True when the edge would leave every pixel unchanged. */
    val isInert: Boolean get() = rangePixels <= 0f || (opacity <= 0f && darkness <= 0f)

    companion object {
        /** Scales the preset's reference-pixel distances to the layer, or null when the edge does nothing. */
        fun of(settings: WatercolorEdgeSettings?, pixelsPerReferencePixel: Float): WatercolorEdge? {
            settings ?: return null
            val scale = pixelsPerReferencePixel.takeIf { it.isFinite() && it > 0f } ?: 1f
            // CSP: Blurring width works only with Process after brush stroke.
            val after = settings.afterStroke || settings.blur > 0f
            return WatercolorEdge(settings.range * scale, if (after) settings.blur * scale else 0f, settings.opacity, settings.darkness, settings.vivid, after)
                .takeUnless { it.isInert }
        }
    }
}

/** Composites one premultiplied ARGB8 stroke pixel onto one layer pixel. */
fun interface StrokePixelCompositor {
    fun composite(destination: Int, source: Int): Int
}
