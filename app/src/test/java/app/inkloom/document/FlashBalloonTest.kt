package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashBalloonTest {
    @Test fun aFlashBalloonHoldsTheDraggedEllipseAtItsCentre() {
        val lines = LayerGenerator.EffectLines(kind = EffectLineKind.FLASH, centerX = .3f, centerY = .6f, innerWidth = .2f, innerHeight = .1f)
        val b = FlashBalloon.of(lines, 1000f, 2000f, "L")
        val left = b.x * 1000f; val top = b.y * 2000f
        assertTrue(left < 200f && left + b.width > 400f)
        assertTrue(top < 1100f && top + b.height > 1300f)
        assertEquals(300f, left + b.width / 2f, .5f)
        assertEquals(1200f, top + b.height / 2f, .5f)
        val flash = b.flash!!
        assertEquals(.5f, flash.centerX, 0f)
        assertEquals(200f, flash.innerWidth * b.width, .5f)
        assertEquals("L", b.layerId)
    }
}
