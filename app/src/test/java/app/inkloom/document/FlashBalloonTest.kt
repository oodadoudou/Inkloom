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

    @Test fun textTypedInsideAFlashBalloonGoesIntoIt() {
        val lines = LayerGenerator.EffectLines(kind = EffectLineKind.FLASH, centerX = .5f, centerY = .5f, innerWidth = .2f, innerHeight = .1f)
        val flash = FlashBalloon.of(lines, 1000f, 2000f, "balloons")
        val page = InkPage(width = 1000f, height = 2000f, layers = listOf(InkLayer(id = "ink", name = "Ink"), InkLayer(id = "balloons", name = "Balloons")),
            elements = listOf(flash))
        val typed = PageElement.Text(x = .5f, y = .5f, text = "BANG", layerId = "ink")
        val stored = BalloonLinks.typedInto(page, typed)
        val balloon = stored.filterIsInstance<PageElement.Balloon>().single()
        val text = stored.filterIsInstance<PageElement.Text>().single()
        assertEquals(text.id, balloon.textId)
        assertEquals("balloons", text.layerId)
        // Centred in the inner ellipse, inside the 200 × 200 opening the lines leave.
        assertEquals(500f, text.x * 1000f + text.width / 2f, .5f)
        assertEquals(1000f, text.y * 2000f + text.height / 2f, .5f)
        assertTrue(text.width <= 200f && text.height <= 200f)
        // Typed away from any balloon, the text stays on its own.
        assertEquals(listOf(typed.copy(x = .05f, y = .05f)), BalloonLinks.typedInto(page, typed.copy(x = .05f, y = .05f)))
    }

    @Test fun aFlashHidesANeighboursOutlineOnlyInsideItsOpening() {
        val lines = LayerGenerator.EffectLines(kind = EffectLineKind.FLASH, centerX = .5f, centerY = .5f, innerWidth = .1f, innerHeight = .1f)
        val flash = FlashBalloon.of(lines, 1000f, 1000f, "balloons")
        val speech = PageElement.Balloon(x = .45f, y = .45f, width = 300f, height = 200f, layerId = "balloons")
        val page = InkPage(width = 1000f, height = 1000f, layers = listOf(InkLayer(id = "balloons", name = "Balloons")), elements = listOf(flash, speech))
        val joined = BalloonGeometry.neighbours(page, speech).single()
        // The 100 × 100 opening at the page centre, in the speech balloon's box (its left top at 450, 450).
        assertEquals(0f, joined.minOf { it.x }, 1f); assertEquals(100f, joined.maxOf { it.x }, 1f)
        assertEquals(0f, joined.minOf { it.y }, 1f); assertEquals(100f, joined.maxOf { it.y }, 1f)
    }
}
