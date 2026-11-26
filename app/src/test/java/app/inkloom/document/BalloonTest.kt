package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class BalloonTest {
    private fun List<ShapeVertex>.near(x: Float, y: Float, tolerance: Float = .05f) =
        any { abs(it.x - x) <= tolerance && abs(it.y - y) <= tolerance }

    @Test fun aTailJoinsTheBodyInOneOutline() {
        val balloon = PageElement.Balloon(x = 0f, y = 0f, shape = BalloonShape.RECTANGLE, tails = listOf(BalloonTail(.5f, 2f)))
        val outline = BalloonGeometry.outline(balloon, 100f, 100f)
        assertTrue(outline.near(50f, 200f))
        // The tail's sides cross the bottom edge; that stretch of edge is no longer part of the outline.
        assertTrue(outline.near(57.333f, 100f)); assertTrue(outline.near(42.667f, 100f))
        assertTrue(outline.none { it.y in 99f..101f && it.x in 43f..57f })
        // The tail's base, inside the body, is gone.
        assertTrue(outline.none { abs(it.y - 50f) < .5f && it.x in 38f..62f })
        assertTrue(outline.near(100f, 100f)); assertTrue(outline.near(0f, 0f))
    }

    @Test fun theJoinOnAWideBodyIsOnlyAsWideAsTheTail() {
        val balloon = PageElement.Balloon(x = 0f, y = 0f, shape = BalloonShape.RECTANGLE, tails = listOf(BalloonTail(.5f, 2f)))
        val join = BalloonGeometry.outline(balloon, 200f, 100f).filter { abs(it.y - 100f) < .01f && it.x in 1f..199f }.map { it.x }.sorted()
        // Base half-width 11 at y 50, tip (100, 200): the sides cross y 100 at 100 ± 11 · 100/150.
        assertEquals(2, join.size)
        assertEquals(92.667f, join[0], .01f); assertEquals(107.333f, join[1], .01f)
    }

    @Test fun noOutlinePointLiesInsideTheEllipse() {
        val balloon = PageElement.Balloon(x = 0f, y = 0f, tails = listOf(BalloonTail(.2f, 1.6f), BalloonTail(1.3f, .9f, curved = true)))
        val outline = BalloonGeometry.outline(balloon, 200f, 100f)
        outline.forEach { p ->
            val inside = ((p.x - 100f) / 100f).let { it * it } + ((p.y - 50f) / 50f).let { it * it }
            assertTrue("point $p is inside the body", inside >= .995f)
        }
        assertTrue(outline.near(40f, 160f)); assertTrue(outline.near(260f, 90f))
    }

    @Test fun aTailTipInsideTheBodyLeavesTheBody() {
        val body = BalloonGeometry.body(BalloonShape.ELLIPSE, 200f, 100f)
        val outline = BalloonGeometry.outline(PageElement.Balloon(x = 0f, y = 0f, tails = listOf(BalloonTail(.6f, .6f))), 200f, 100f)
        assertEquals(body.size, outline.size)
        outline.forEach { p -> assertTrue(body.near(p.x, p.y, .5f)) }
    }

    @Test fun curvedTailsBendSideways() {
        val straight = BalloonGeometry.tail(BalloonTail(.5f, 2f), 100f, 100f)!!
        val curved = BalloonGeometry.tail(BalloonTail(.5f, 2f, curved = true, bend = .3f), 100f, 100f)!!
        assertEquals(3, straight.size)
        assertTrue(curved.size > 3)
        assertTrue(curved.near(50f, 200f))
        assertTrue(curved.any { abs(it.x - 50f) > 20f && it.y in 110f..190f })
        assertNull(BalloonGeometry.tail(BalloonTail(.5f, .5f), 100f, 100f))
    }

    @Test fun everyShapeStaysInsideItsBox() {
        BalloonShape.entries.forEach { shape ->
            val body = BalloonGeometry.body(shape, 300f, 120f)
            assertTrue(shape.name, body.size >= 4)
            body.forEach { assertTrue(it.x in -.01f..300.01f && it.y in -.01f..120.01f) }
        }
    }

    @Test fun linkedTextFitsTheBalloonAndMovesWithIt() {
        val created = BalloonLinks.create(BalloonShape.ELLIPSE, " こんにちは ", .1f, .2f, 1000f, 2000f)
        val balloon = created[0] as PageElement.Balloon
        val text = created[1] as PageElement.Text
        assertEquals(text.id, balloon.textId)
        assertEquals("こんにちは", text.text)
        assertTrue(text.centered && text.wrap)
        assertEquals(balloon.x * 1000f + balloon.width / 2f, text.x * 1000f + text.width / 2f, .01f)
        assertEquals(balloon.y * 2000f + balloon.height / 2f, text.y * 2000f + text.height / 2f, .01f)
        val page = InkPage(width = 1000f, height = 2000f, elements = created)

        val moved = balloon.copy(x = .3f, rotationDegrees = 15f)
        val afterBalloon = BalloonLinks.upserts(page, moved) { it }
        assertEquals(moved, afterBalloon[0])
        val follower = afterBalloon[1] as PageElement.Text
        assertEquals(.3f * 1000f + balloon.width / 2f, follower.x * 1000f + follower.width / 2f, .01f)
        assertEquals(15f, follower.rotationDegrees)

        val dragged = BalloonLinks.upserts(page, text.copy(x = text.x + .05f, y = text.y + .01f)) { it }
        assertEquals(balloon.x + .05f, (dragged[0] as PageElement.Balloon).x, 1e-5f)
        assertEquals(balloon.y + .01f, (dragged[0] as PageElement.Balloon).y, 1e-5f)
        assertEquals(2, dragged.size)
    }

    @Test fun plainTextIsFittedAndOtherObjectsPassThrough() {
        val page = InkPage(width = 100f, height = 100f)
        val text = PageElement.Text(x = 0f, y = 0f, text = "a")
        assertEquals(listOf(text.copy(height = 1f)), BalloonLinks.upserts(page, text) { it.copy(height = 1f) })
        val shape = PageElement.Shape(x = 0f, y = 0f, width = 1f, height = 1f)
        assertEquals(listOf(shape), BalloonLinks.upserts(page, shape) { it })
        assertEquals(1, BalloonLinks.create(BalloonShape.CLOUD, " ", 0f, 0f, 100f, 100f).size)
    }

    @Test fun tailTipsMapToThePageThroughTheBalloonsRotation() {
        val balloon = PageElement.Balloon(x = .1f, y = .2f, width = 200f, height = 100f, rotationDegrees = 90f)
        val tail = BalloonTail(.5f, 1.5f)
        val tip = BalloonGeometry.tipOnPage(balloon, tail, 1000f, 1000f)
        // Centre (200, 250); the tip 100 below it turns to 100 left of it.
        assertEquals(100f, tip.x, .01f); assertEquals(250f, tip.y, .01f)
        val back = BalloonGeometry.tipFromPage(balloon, tail, tip.x, tip.y, 1000f, 1000f)
        assertEquals(.5f, back.tipX, 1e-4f); assertEquals(1.5f, back.tipY, 1e-4f)
        val moved = BalloonGeometry.tipFromPage(balloon, tail, 200f, 450f, 1000f, 1000f)
        assertEquals(1.5f, moved.tipX, 1e-4f); assertEquals(.5f, moved.tipY, 1e-4f)
    }

    @Test fun copiesKeepTheirBalloonLinks() {
        val text = PageElement.Text(id = "t", x = 0f, y = 0f, text = "a")
        val balloon = PageElement.Balloon(id = "b", x = 0f, y = 0f, textId = "t")
        val copies = BalloonLinks.relinked(listOf(balloon, text), listOf(balloon.copy(id = "b2"), text.copy(id = "t2")))
        assertEquals("t2", (copies[0] as PageElement.Balloon).textId)
        assertNull((BalloonLinks.relinked(listOf(balloon), listOf(balloon.copy(id = "b3")))[0] as PageElement.Balloon).textId)
    }
}
