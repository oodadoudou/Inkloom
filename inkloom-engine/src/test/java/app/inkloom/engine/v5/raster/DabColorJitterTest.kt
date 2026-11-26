package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.ColorJitterSettings
import app.inkloom.engine.v5.material.BrushTipMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DabColorJitterTest {
    private val red = 0xffd03020.toInt()
    private val blue = 0xff2040e0.toInt()

    @Test fun subColorMixMovesEachDabPartWayTowardTheSubColor() {
        val amounts = ColorJitterAmounts(subColor = 1f)
        val colours = (0L until 60L).map { DabColorJitter.shift(red, blue, amounts, it, 9) }
        assertTrue("dabs differ", colours.distinct().size > 30)
        colours.forEach { colour ->
            val r = colour ushr 16 and 255
            val b = colour and 255
            assertTrue("between red and blue: ${Integer.toHexString(colour)}", r in 0x20..0xd0 && b in 0x20..0xe0)
            assertEquals("alpha kept", 0xff, colour ushr 24)
        }
        assertTrue("some dabs reach far toward blue", colours.any { (it and 255) > 0xa0 })
        val small = ColorJitterAmounts(subColor = .25f)
        assertTrue("a small mix stays near red",
            (0L until 60L).all { (DabColorJitter.shift(red, blue, small, it, 9) ushr 16 and 255) > 0x9c })
    }

    @Test fun mixIsLinearPerChannelAndKeepsAlpha() {
        assertEquals(0x80786878.toInt(), DabColorJitter.mix(0x80a090a0.toInt(), 0xff504050.toInt(), .5f))
        assertEquals(red, DabColorJitter.mix(red, blue, 0f))
        assertEquals(blue, DabColorJitter.mix(red, blue, 1f))
    }

    @Test fun noAmountsNoChange() {
        assertEquals(red, DabColorJitter.shift(red, blue, ColorJitterAmounts.NONE, 5L, 1))
        assertFalse(ColorJitterAmounts.NONE.isActive)
    }

    @Test fun perStrokeColourIsHeldForTheWholeStrokeAndDiffersBetweenStrokes() {
        val definition = StampBrushDefinition(diameterPixels = 8f, colorArgb = red, tips = listOf(BrushTipMask(1, 1, byteArrayOf(-1))),
            renderSeed = 21, strokeColorJitter = ColorJitterAmounts(hueDegrees = 40f, value = .2f))
        val stroke = StampPaintOp.strokeColor(definition, 7L)
        assertEquals("held for the stroke", stroke, StampPaintOp.strokeColor(definition, 7L))
        assertEquals("no per-dab jitter: every dab is the stroke colour", stroke, StampPaintOp.dabColor(definition, stroke, 99L))
        val strokes = (1L..20L).map { StampPaintOp.strokeColor(definition, it) }
        assertTrue("strokes differ", strokes.distinct().size > 10)
        assertTrue(definition.jittersColor)
    }

    @Test fun perStrokeAndPerDabDrawsAreIndependent() {
        val amounts = ColorJitterAmounts(hueDegrees = 30f)
        val dab = DabColorJitter.shift(red, blue, amounts, 4L, 3)
        val stroke = DabColorJitter.shift(red, blue, amounts, 4L, 3, DabColorJitter.STROKE_SALT)
        assertNotEquals(dab, stroke)
    }

    @Test fun presetSettingsSplitIntoPerDabAndPerStrokeAmounts() {
        val settings = ColorJitterSettings(hueDegrees = 10f, saturation = .1f, value = .2f, subColorMix = .3f,
            strokeHueDegrees = 40f, strokeSaturation = .4f, strokeValue = .5f, strokeSubColorMix = .6f)
        assertEquals(ColorJitterAmounts(10f, .1f, .2f, .3f), settings.perDab())
        assertEquals(ColorJitterAmounts(40f, .4f, .5f, .6f), settings.perStroke())
    }

    @Test(expected = IllegalArgumentException::class) fun subColorMixAboveOneIsRejected() {
        ColorJitterSettings(subColorMix = 1.5f)
    }

    @Test(expected = IllegalArgumentException::class) fun strokeHueAboveHalfATurnIsRejected() {
        ColorJitterSettings(strokeHueDegrees = 200f)
    }
}
