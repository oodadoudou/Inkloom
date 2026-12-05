package app.inkloom.ui

import app.inkloom.document.PageElement
import app.inkloom.document.StructuredElementTransform
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorStroke
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.tools.SelectionAffineTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class TransformedVectorsTest {
    private val frame = VectorFrame(200, 100, pixelsPerUnit = 2f)
    private val line = VectorStroke(id = "a", points = listOf(.1f, .5f, 1f, .3f, .5f, 1f), colorArgb = -1, diameter = 10f)
    private val other = VectorStroke(id = "b", points = listOf(.6f, .2f, 1f, .7f, .2f, 1f), colorArgb = -1, diameter = 4f)

    @Test fun selectedLinesMoveAndScaleTheirWidth() {
        val content = VectorLayerContent(listOf(line, other))
        val doubled = SelectionAffineTransform(centerX = 40f, centerY = 50f, scaleX = 2f, scaleY = 2f, translateX = 10f)
        val moved = TransformedVectors.apply(content, setOf("a"), frame, doubled)
        val a = moved.strokes[0]
        // (20 − 40) × 2 + 40 + 10 = 10 px; (60 − 40) × 2 + 40 + 10 = 90 px.
        assertEquals(.05f, a.x(0), 1e-4f); assertEquals(.45f, a.x(1), 1e-4f); assertEquals(.5f, a.y(0), 1e-4f)
        assertEquals(20f, a.diameter, 1e-3f)
        assertSame("unselected lines are untouched", other, moved.strokes[1])
    }

    @Test fun withoutChangeLineWidthScaledLinesKeepTheirWidth() {
        val doubled = SelectionAffineTransform(centerX = 40f, centerY = 50f, scaleX = 2f, scaleY = 2f)
        val moved = TransformedVectors.apply(VectorLayerContent(listOf(line)), setOf("a"), frame, doubled, scaleWidth = false).strokes[0]
        assertEquals(10f, moved.diameter, 1e-3f)
        assertEquals(0f, moved.x(0), 1e-4f)
    }

    @Test fun changeLineWidthWidensAShapesLineWithTheObject() {
        val shape = PageElement.Shape(x = 10f, y = 10f, width = 20f, height = 20f, strokeWidth = 3f)
        val doubled = SelectionAffineTransform(centerX = 20f, centerY = 20f, scaleX = 2f, scaleY = 2f)
        val kept = StructuredElementTransform.map(shape, doubled, 100, 100, 100f, 100f) as PageElement.Shape
        val widened = StructuredElementTransform.map(shape, doubled, 100, 100, 100f, 100f, scaleLines = true) as PageElement.Shape
        assertEquals(3f, kept.strokeWidth, 1e-4f)
        assertEquals(6f, widened.strokeWidth, 1e-4f)
        assertEquals(40f, widened.width, 1e-3f)
    }

    @Test fun pathBoundsUseTheCentreLineOnly() {
        assertEquals(PixelRect(20, 50, 60, 51), TransformedVectors.pathBounds(VectorLayerContent(listOf(line)), setOf("a"), frame))
    }

    @Test fun textFramesIncludeRotation() {
        // Positions are page fractions: .25 of a 40-unit page is 10 units across.
        val text = PageElement.Text(x = .25f, y = .25f, width = 20f, height = 10f, rotationDegrees = 90f, text = "Hi")
        assertEquals(PixelRect(15, 5, 25, 25), TransformedVectors.frameBounds(listOf(text), 1f, 1f, 40f, 40f))
        // On a page cut to its right half, .625 of the whole page is .25 of the 40-unit visible page.
        assertEquals(PixelRect(15, 5, 25, 25), TransformedVectors.frameBounds(listOf(text.copy(x = .625f)), 1f, 1f, 40f, 40f,
            app.inkloom.document.PageCrop(left = .5f, top = 0f, right = 1f, bottom = 1f)))
    }
}
