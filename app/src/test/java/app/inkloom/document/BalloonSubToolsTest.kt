package app.inkloom.document

import app.inkloom.settings.BalloonTool
import app.inkloom.settings.BalloonToolSettings
import app.inkloom.settings.PolylineCurve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's rounded, rectangle and curve balloons and the tail's width as a length. */
class BalloonSubToolsTest {
    private val page = InkPage(width = 1000f, height = 1000f, layers = listOf(InkLayer(id = "ink", name = "Ink")))
    private val black = 0xFF000000.toInt()

    @Test fun `a rectangle balloon with roundness is drawn with rounded corners and turned as adjusted`() {
        val gesture = BalloonGesture.Ellipse(100f, 100f, 500f, 300f, BalloonShape.RECTANGLE, corner = .5f, angleDegrees = 30f)
        val made = BalloonToolEdits.create(page, gesture, BalloonToolSettings(), black, black, "ink").single() as PageElement.Balloon
        assertEquals(BalloonShape.ROUNDED, made.shape)
        assertEquals(30f, made.rotationDegrees, 0f)
        // The box corner lies outside a rounded outline.
        val body = BalloonGeometry.bodyOf(made, made.width, made.height)
        assertTrue(body.none { it.x < 1f && it.y < 1f })
    }

    @Test fun `a cubic curve balloon runs through its anchors`() {
        val points = listOf(ShapeVertex(0f, 0f), ShapeVertex(100f, -50f), ShapeVertex(200f, -50f), ShapeVertex(300f, 0f),
            ShapeVertex(300f, 200f), ShapeVertex(0f, 200f))
        val outline = BalloonToolEdits.curveOutline(points, PolylineCurve.CUBIC).points
        assertTrue(outline.any { kotlin.math.abs(it.x - 300f) < .01f && kotlin.math.abs(it.y) < .01f })
        assertTrue("the curve stays inside its control points", outline.none { it.y < -50f })
    }

    @Test fun `the tail is as wide as Width of tail in pixels`() {
        val balloon = PageElement.Balloon(x = .1f, y = .1f, width = 400f, height = 200f, layerId = "ink")
        val onPage = page.copy(elements = listOf(balloon))
        val path = listOf(ShapeVertex(300f, 200f), ShapeVertex(300f, 500f))
        val tail = BalloonToolEdits.withTail(onPage, balloon, path, BalloonToolSettings(tool = BalloonTool.TAIL, tailWidthPx = 40f))!!.tails.single()
        assertEquals(40f, tail.baseWidth * 200f, .01f)
        val round = BalloonToolEdits.withTail(onPage, balloon, path, BalloonToolSettings(tool = BalloonTool.ROUND_TAIL))!!.tails.single()
        assertTrue(round.rounded)
    }
}
