package app.inkloom.engine.v5.composite

import app.inkloom.brushpresetv5.BrushBlendMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class StrokeBlendTest {
    private val scratch = FloatArray(4)

    private fun blend(destination: Long, source: Long, mode: BrushBlendMode, preserveAlpha: Boolean = false): String =
        "%08X".format(StrokeBlend.composite(destination.toInt(), source.toInt(), mode, preserveAlpha, scratch))

    @Test fun separableModesMatchTheirEquationsOnOpaquePixels() {
        assertEquals("FF800000", blend(0xFF808080, 0xFFFF0000, BrushBlendMode.MULTIPLY))
        assertEquals("FFC0C0C0", blend(0xFF808080, 0xFF808080, BrushBlendMode.SCREEN))
        assertEquals("FF202010", blend(0xFF204060, 0xFF402010, BrushBlendMode.DARKEN))
        assertEquals("FF404060", blend(0xFF204060, 0xFF402010, BrushBlendMode.LIGHTEN))
        assertEquals("FFFFFFFF", blend(0xFF808080, 0xFF808080, BrushBlendMode.ADD))
        assertEquals("FFFFFFFF", blend(0xFF808080, 0xFFC0C0C0, BrushBlendMode.ADD_GLOW))
        assertEquals("FF404040", blend(0xFF808080, 0xFF404040, BrushBlendMode.SUBTRACT))
        assertEquals("FF404040", blend(0xFF808080, 0xFFC0C0C0, BrushBlendMode.DIFFERENCE))
        assertEquals("FF818181", blend(0xFFC0C0C0, 0xFFC0C0C0, BrushBlendMode.LINEAR_BURN))
        assertEquals("FF000000", blend(0xFF404040, 0xFF808080, BrushBlendMode.COLOR_BURN))
        assertEquals("FFFFFFFF", blend(0xFF404040, 0xFFC0C0C0, BrushBlendMode.COLOR_DODGE))
        assertEquals("FFFFFFFF", blend(0xFF404040, 0xFFC0C0C0, BrushBlendMode.GLOW_DODGE))
        assertEquals("FF666666", blend(0xFF404040, 0xFFCCCCCC, BrushBlendMode.OVERLAY))
        // A light source screens: .25 + .6 - .25 x .6.
        assertEquals("FFB3B3B3", blend(0xFF404040, 0xFFCCCCCC, BrushBlendMode.HARD_LIGHT))
        assertEquals("FF404040", blend(0xFF808080, 0xFF000000, BrushBlendMode.SOFT_LIGHT))
    }

    /** The W3C formulas, except that Saturation gives a grey the source's hue, as the reference app does. */
    @Test fun nonSeparableModesFollowTheReferenceFormulas() {
        assertEquals("FFFF4A4A", blend(0xFF808080, 0xFFFF0000, BrushBlendMode.COLOR))
        assertEquals("FFFF4A4A", blend(0xFFFF0000, 0xFF808080, BrushBlendMode.BRIGHTNESS))
        assertEquals("FF3636FF", blend(0xFFFF0000, 0xFF0000FF, BrushBlendMode.HUE))
        assertEquals("FFFF4A4A", blend(0xFF808080, 0xFFFF0000, BrushBlendMode.SATURATION))
    }

    @Test fun porterDuffModesBehindAndErase() {
        assertEquals("FF102030", blend(0xFF102030, 0xFF0000FF, BrushBlendMode.BEHIND))
        assertEquals("FF0000FF", blend(0x00000000, 0xFF0000FF, BrushBlendMode.BEHIND))
        assertEquals("FF80007F", blend(0x80800000, 0xFF0000FF, BrushBlendMode.BEHIND))
        assertEquals("7F3F3F3F", blend(0xFF808080, 0x80000000, BrushBlendMode.ERASE))
    }

    @Test fun blendedModesPaintPlainlyOverTransparencyAndMixBySourceAlpha() {
        assertEquals("FFFF0000", blend(0x00000000, 0xFFFF0000, BrushBlendMode.MULTIPLY))
        assertEquals("FFFF7F7F", blend(0xFFFFFFFF, 0x80800000, BrushBlendMode.MULTIPLY))
        assertEquals("FF102030", blend(0xFF102030, 0x00000000, BrushBlendMode.MULTIPLY))
    }

    @Test fun preserveAlphaKeepsTheLayerCoverage() {
        assertEquals("00000000", blend(0x00000000, 0xFFFF0000, BrushBlendMode.MULTIPLY, preserveAlpha = true))
        assertEquals("80000000", blend(0x80404040, 0xFF000000, BrushBlendMode.MULTIPLY, preserveAlpha = true))
        assertEquals("80404040", blend(0x80404040, 0xFF0000FF, BrushBlendMode.BEHIND, preserveAlpha = true))
    }

    @Test fun everyModeExceptPorterDuffHasALayerEquation() {
        BrushBlendMode.entries.filterNot { it == BrushBlendMode.BEHIND || it == BrushBlendMode.ERASE }
            .forEach { assertNotNull(it.name, StrokeBlend.pixelMode(it)) }
    }
}
