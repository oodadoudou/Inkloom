package app.inkloom.color

import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.brushpresetv5.WetMixSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TransparentInkTest {
    private fun preset(family: BrushFamily) = BrushPresetV5(
        identity = PresetIdentity("ink", "Ink", family = family, renderBrushId = "ink"),
        renderSeed = 3, tip = TipSettings(size = 12f), deposition = DepositionSettings(),
        dynamics = DynamicsSettings(PressureMappings(), TiltMappings()),
        wetMix = if (family == BrushFamily.WET_PAINT) WetMixSettings(charge = .5f, attack = .5f) else null,
    )

    @Test fun zeroAlphaIsTheTransparentColour() {
        assertTrue(TransparentInk.isTransparent(TransparentInk.COLOR))
        assertTrue(TransparentInk.isTransparent(0x00fedcba))
        assertFalse(TransparentInk.isTransparent(0x01000000))
        assertEquals(TransparentInk.COLOR, TransparentInk.ink(0xff112233.toInt(), transparent = true))
        assertEquals(0xff112233.toInt(), TransparentInk.ink(0xff112233.toInt(), transparent = false))
    }

    @Test fun aPaintBrushBecomesAnEraserWithTheSameTip() {
        val paint = preset(BrushFamily.INK)
        val eraser = requireNotNull(TransparentInk.eraserOf(paint))
        assertEquals(BrushOutput.ERASE, eraser.output)
        assertEquals(paint.tip, eraser.tip)
        assertEquals(paint.identity, eraser.identity)
        assertSame("an eraser stays itself", eraser, TransparentInk.eraserOf(eraser))
        assertNull("wet paint cannot erase", TransparentInk.eraserOf(preset(BrushFamily.WET_PAINT)))
    }

    @Test fun replaceMovesPremultipliedPixelsTowardTheGradient() {
        val red = 0xffff0000.toInt()
        assertEquals("a clear stop erases", 0, TransparentInk.replace(red, 0, 255))
        assertEquals("no coverage keeps the pixel", red, TransparentInk.replace(red, 0, 0))
        assertEquals(0x7f7f0000, TransparentInk.replace(red, 0, 128))
        assertEquals(0xff0000ff.toInt(), TransparentInk.replace(red, 0xff0000ff.toInt(), 255))
    }
}
