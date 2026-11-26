package app.inkloom.engine.v5.composite

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.engine.v5.surface.StrokePixelCompositor

/**
 * Per-pixel brush blending on premultiplied ARGB8, built on [PixelBlendMath]. Every call is
 * allocation-free; [scratch] must hold at least four floats.
 */
object StrokeBlend {
    /** The layer blend equation a brush mode uses; null for the Porter-Duff modes Behind and Erase. */
    fun pixelMode(mode: BrushBlendMode): PixelBlendMode? = when (mode) {
        BrushBlendMode.NORMAL -> PixelBlendMode.NORMAL
        BrushBlendMode.DARKEN -> PixelBlendMode.DARKEN
        BrushBlendMode.MULTIPLY -> PixelBlendMode.MULTIPLY
        BrushBlendMode.COLOR_BURN -> PixelBlendMode.COLOR_BURN
        BrushBlendMode.LINEAR_BURN -> PixelBlendMode.LINEAR_BURN
        BrushBlendMode.SUBTRACT -> PixelBlendMode.SUBTRACT
        BrushBlendMode.LIGHTEN -> PixelBlendMode.LIGHTEN
        BrushBlendMode.SCREEN -> PixelBlendMode.SCREEN
        BrushBlendMode.COLOR_DODGE -> PixelBlendMode.COLOR_DODGE
        BrushBlendMode.GLOW_DODGE -> PixelBlendMode.GLOW_DODGE
        BrushBlendMode.ADD -> PixelBlendMode.ADD
        BrushBlendMode.ADD_GLOW -> PixelBlendMode.ADD_GLOW
        BrushBlendMode.OVERLAY -> PixelBlendMode.OVERLAY
        BrushBlendMode.SOFT_LIGHT -> PixelBlendMode.SOFT_LIGHT
        BrushBlendMode.HARD_LIGHT -> PixelBlendMode.HARD_LIGHT
        BrushBlendMode.DIFFERENCE -> PixelBlendMode.DIFFERENCE
        BrushBlendMode.HUE -> PixelBlendMode.HUE
        BrushBlendMode.SATURATION -> PixelBlendMode.SATURATION
        BrushBlendMode.COLOR -> PixelBlendMode.COLOR
        BrushBlendMode.BRIGHTNESS -> PixelBlendMode.LUMINOSITY
        BrushBlendMode.BEHIND, BrushBlendMode.ERASE -> null
    }

    /** A compositor that owns its scratch, for one publish or one preview pass. */
    fun compositor(mode: BrushBlendMode, preserveAlpha: Boolean): StrokePixelCompositor {
        val scratch = FloatArray(4)
        return StrokePixelCompositor { destination, source -> composite(destination, source, mode, preserveAlpha, scratch) }
    }

    /**
     * [source] blended onto [destination] with [mode]. [preserveAlpha] (alpha lock) keeps the
     * destination's coverage: the blended colour lands only where the layer already has pixels.
     */
    fun composite(destination: Int, source: Int, mode: BrushBlendMode, preserveAlpha: Boolean, scratch: FloatArray): Int {
        val sourceAlpha = source ushr 24
        if (sourceAlpha == 0) return destination
        val destinationAlpha = destination ushr 24
        if (mode == BrushBlendMode.ERASE) return scale(destination, 255 - sourceAlpha)
        if (preserveAlpha && destinationAlpha == 0) return destination
        if (mode == BrushBlendMode.BEHIND) {
            return if (preserveAlpha) destination else over(destination, source)
        }
        val pixelMode = pixelMode(mode) ?: return destination
        if (!preserveAlpha) {
            PixelBlendMath.compositeInto(
                channel(source, 16), channel(source, 8), channel(source, 0), sourceAlpha / 255f,
                channel(destination, 16), channel(destination, 8), channel(destination, 0), destinationAlpha / 255f,
                pixelMode, 1f, scratch, true,
            )
            return pack(scratch[0], scratch[1], scratch[2], scratch[3])
        }
        // Blend against the layer's straight colour as if opaque, then restore its coverage.
        val coverage = destinationAlpha / 255f
        PixelBlendMath.compositeInto(
            channel(source, 16), channel(source, 8), channel(source, 0), sourceAlpha / 255f,
            channel(destination, 16) / coverage, channel(destination, 8) / coverage, channel(destination, 0) / coverage, 1f,
            pixelMode, 1f, scratch, true,
        )
        return pack(scratch[0] * coverage, scratch[1] * coverage, scratch[2] * coverage, coverage)
    }

    private fun channel(pixel: Int, shift: Int): Float = (pixel ushr shift and 0xff) / 255f

    private fun pack(red: Float, green: Float, blue: Float, alpha: Float): Int {
        val a = (alpha * 255f + .5f).toInt().coerceIn(0, 255)
        if (a == 0) return 0
        val r = (red * 255f + .5f).toInt().coerceIn(0, a)
        val g = (green * 255f + .5f).toInt().coerceIn(0, a)
        val b = (blue * 255f + .5f).toInt().coerceIn(0, a)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun over(top: Int, bottom: Int): Int {
        val inverse = 255 - (top ushr 24)
        if (inverse == 0) return top
        return (((top ushr 24) + (bottom ushr 24) * inverse / 255).coerceAtMost(255) shl 24) or
            (((top ushr 16 and 0xff) + (bottom ushr 16 and 0xff) * inverse / 255).coerceAtMost(255) shl 16) or
            (((top ushr 8 and 0xff) + (bottom ushr 8 and 0xff) * inverse / 255).coerceAtMost(255) shl 8) or
            ((top and 0xff) + (bottom and 0xff) * inverse / 255).coerceAtMost(255)
    }

    private fun scale(pixel: Int, keep: Int): Int =
        (((pixel ushr 24) * keep / 255) shl 24) or
            (((pixel ushr 16 and 0xff) * keep / 255) shl 16) or
            (((pixel ushr 8 and 0xff) * keep / 255) shl 8) or
            ((pixel and 0xff) * keep / 255)
}
