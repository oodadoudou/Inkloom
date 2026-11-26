package app.inkloom.color

import app.inkloom.brushpresetv5.BrushExecutionCapabilityResolution
import app.inkloom.brushpresetv5.BrushExecutionCapabilityResolver
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.CompiledBrushProgramV5

/**
 * CSP's transparent drawing colour: with it, brushes, figures, fills and gradients erase with
 * their own shape and texture. On the canvas it is any ink colour with zero alpha.
 */
object TransparentInk {
    const val COLOR: Int = 0

    fun isTransparent(argb: Int): Boolean = argb ushr 24 == 0

    /** The ink the canvas draws with: [color], or [COLOR] while the transparent colour is chosen. */
    fun ink(color: Int, transparent: Boolean): Int = if (transparent) COLOR else color

    /** [preset] turned into an eraser with the same tip, or null when its engine cannot erase. */
    fun eraserOf(preset: BrushPresetV5): BrushPresetV5? {
        if (preset.output == BrushOutput.ERASE) return preset
        val eraser = preset.copy(output = BrushOutput.ERASE)
        val resolution = BrushExecutionCapabilityResolver.resolve(CompiledBrushProgramV5.compile(eraser))
        return eraser.takeIf { resolution == BrushExecutionCapabilityResolution.Supported }
    }

    /**
     * [destination] moved [coverage] (0..255) of the way to [source], both premultiplied: a gradient
     * drawn with the transparent colour replaces pixels, so its clear stops erase.
     */
    fun replace(destination: Int, source: Int, coverage: Int): Int {
        val t = coverage.coerceIn(0, 255)
        if (t == 0) return destination
        if (t == 255) return source
        fun channel(shift: Int): Int {
            val from = destination ushr shift and 255
            val to = source ushr shift and 255
            return (from * (255 - t) + to * t + 127) / 255 shl shift
        }
        return channel(24) or channel(16) or channel(8) or channel(0)
    }
}
