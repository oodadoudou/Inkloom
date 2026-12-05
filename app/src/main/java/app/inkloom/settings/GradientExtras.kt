package app.inkloom.settings

import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import kotlinx.serialization.Serializable

/** Gradient tool settings kept beside AppSettings' own: CSP's Anti-aliasing (FillAntiAlias, on for the plain gradients). */
@Serializable
data class GradientExtras(val antiAlias: Boolean = true) {
    companion object {
        /** The selection a gradient fills: with Anti-aliasing off its soft edge is cut hard, half-covered pixels in, the rest out. */
        fun selection(mask: MaskTileSurfaceSnapshot?, antiAlias: Boolean): MaskTileSurfaceSnapshot? =
            if (antiAlias || mask == null) mask else mask.thresholded(HARD_EDGE)

        private const val HARD_EDGE = 128
    }
}
