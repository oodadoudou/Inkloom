package app.inkloom.document

import app.inkloom.settings.BalloonLineFill
import app.inkloom.settings.BalloonTailBend
import app.inkloom.settings.BalloonToolSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

/** CSP's Balloon tools: drawing balloons, taking text in, tails, and balloons on one layer combining. */
class BalloonToolsTest {
    private val page = InkPage(width = 1000f, height = 1000f, layers = listOf(InkLayer(id = "ink", name = "Ink")))
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    @Test fun `an ellipse balloon is the dragged box with the line and fill chosen`() {
        val made = BalloonToolEdits.create(page, BalloonGesture.Ellipse(500f, 400f, 100f, 100f), BalloonToolSettings(lineWidth = 6f), black, white, "ink")
        val balloon = made.single() as PageElement.Balloon
        assertEquals(.1f, balloon.x, 1e-5f); assertEquals(.1f, balloon.y, 1e-5f)
        assertEquals(400f, balloon.width); assertEquals(300f, balloon.height)
        assertEquals(0xFF000000L, balloon.lineArgb); assertEquals(0xFFFFFFFFL, balloon.fillArgb); assertEquals(6f, balloon.lineWidth)
        val fillOnly = BalloonToolEdits.create(page, BalloonGesture.Ellipse(0f, 0f, 100f, 100f), BalloonToolSettings(lineFill = BalloonLineFill.FILL),
            0xFF336699.toInt(), white, "ink").single() as PageElement.Balloon
        assertEquals("Create fill fills with the drawing colour, no line", 0xFF336699L, fillOnly.fillArgb); assertEquals(0f, fillOnly.lineWidth)
        assertTrue("a tiny drag makes nothing", BalloonToolEdits.create(page, BalloonGesture.Ellipse(0f, 0f, 3f, 3f), BalloonToolSettings(), black, white, "ink").isEmpty())
    }

    @Test fun `a drawn balloon keeps its own outline, as a curve for the curve balloon`() {
        val points = listOf(ShapeVertex(100f, 100f), ShapeVertex(300f, 120f), ShapeVertex(280f, 300f), ShapeVertex(90f, 260f))
        val pen = BalloonToolEdits.create(page, BalloonGesture.Outline(points, smooth = false), BalloonToolSettings(), black, white, "ink").single() as PageElement.Balloon
        assertEquals(BalloonShape.CUSTOM, pen.shape)
        assertEquals(4, BalloonGeometry.bodyOf(pen, pen.width, pen.height).size)
        val body = BalloonGeometry.bodyOf(pen, pen.width, pen.height)
        assertEquals(points[0].x - 90f, body[0].x, 1e-3f); assertEquals(points[0].y - 100f, body[0].y, 1e-3f)
        val curve = pen.copy(smooth = true)
        val smooth = BalloonGeometry.bodyOf(curve, curve.width, curve.height)
        assertTrue("the curve passes through the tapped points", points.all { p -> smooth.any { abs(it.x - (p.x - 90f)) < .01f && abs(it.y - (p.y - 100f)) < .01f } })
        assertTrue(smooth.size > points.size * 4)
    }

    @Test fun `a balloon drawn over a text takes it in, on the text's layer`() {
        val text = PageElement.Text(x = .2f, y = .2f, width = 200f, height = 80f, text = "Hi", layerId = "words")
        val withText = page.copy(layers = page.layers + InkLayer(id = "words", name = "Words"), elements = listOf(text))
        val balloon = BalloonToolEdits.create(withText, BalloonGesture.Ellipse(150f, 150f, 450f, 330f), BalloonToolSettings(), black, white, "ink")
            .single() as PageElement.Balloon
        assertEquals(text.id, balloon.textId); assertEquals("words", balloon.layerId)
        val apart = BalloonToolEdits.create(withText, BalloonGesture.Ellipse(600f, 600f, 900f, 900f), BalloonToolSettings(), black, white, "ink").single() as PageElement.Balloon
        assertNull(apart.textId)
        val off = BalloonToolEdits.create(withText, BalloonGesture.Ellipse(150f, 150f, 450f, 330f), BalloonToolSettings(combineText = false), black, white, "ink")
            .single() as PageElement.Balloon
        assertNull(off.textId)
    }

    @Test fun `a tail drawn out of a balloon ends at the release point and bends through the drawn points`() {
        val balloon = PageElement.Balloon(x = .1f, y = .1f, width = 400f, height = 300f, layerId = "ink")
        val onPage = page.copy(elements = listOf(balloon))
        assertEquals(balloon.id, BalloonToolEdits.balloonAt(onPage, 300f, 250f)?.id)
        assertNull(BalloonToolEdits.balloonAt(onPage, 900f, 900f))
        val path = listOf(ShapeVertex(300f, 250f), ShapeVertex(380f, 420f), ShapeVertex(500f, 520f), ShapeVertex(520f, 700f))
        val straight = BalloonToolEdits.withTail(onPage, balloon, path, BalloonToolSettings())!!.tails.single()
        val tip = BalloonGeometry.tipOnPage(balloon, straight, page.width, page.height)
        assertEquals(520f, tip.x, .5f); assertEquals(700f, tip.y, .5f)
        assertTrue(straight.points.isEmpty())
        val spline = BalloonToolEdits.withTail(onPage, balloon, path, BalloonToolSettings(tailBend = BalloonTailBend.SPLINE))!!.tails.single()
        assertEquals(2, spline.points.size); assertTrue(spline.curved)
        val line = BalloonGeometry.tailPath(spline, balloon.width, balloon.height)
        assertTrue("the spline goes through the drawn bend", line.any { hypot(it.x - 280f, it.y - 320f) < 1f })
        assertNotNull(BalloonGeometry.tail(spline, balloon.width, balloon.height))
        val rounded = spline.copy(rounded = true)
        val ovals = BalloonGeometry.outlines(balloon.copy(tails = listOf(rounded)), balloon.width, balloon.height)
        assertEquals("the body and three ovals", 4, ovals.size)
    }

    @Test fun `balloons on one layer leave out each other's insides, others do not`() {
        val a = PageElement.Balloon(x = .1f, y = .1f, width = 400f, height = 300f, layerId = "ink")
        val b = PageElement.Balloon(x = .35f, y = .15f, width = 400f, height = 300f, layerId = "ink")
        val c = PageElement.Balloon(x = .35f, y = .15f, width = 400f, height = 300f, layerId = "other")
        val far = PageElement.Balloon(x = .7f, y = .7f, width = 200f, height = 200f, layerId = "ink")
        val combined = page.copy(elements = listOf(a, b, c, far))
        val around = BalloonGeometry.neighbours(combined, a)
        assertEquals("only the overlapping balloon of the same layer", 1, around.size)
        // b's outline in a's box: b's left edge lies 250 page units right of a's left.
        assertEquals(250f, around.single().minOf { it.x }, 1f)
    }
}
