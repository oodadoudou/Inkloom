package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.assertNear
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.line
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorIntersectionEraseTest {
    private val across = line(20f, 50f, 100f, 50f, 180f, 50f, id = "across")
    private val left = line(60f, 10f, 60f, 90f, id = "left")
    private val right = line(120f, 10f, 120f, 90f, id = "right")
    private val content = VectorLayerContent(listOf(across, left, right))

    private fun erase(content: VectorLayerContent, vararg xy: Float) =
        VectorGeometry.erase(content, xy.toList(), 3f, VectorEraseMode.UP_TO_INTERSECTION, frame)

    private fun span(stroke: VectorStroke) = px(stroke, 0) to px(stroke, stroke.pointCount - 1)

    @Test fun erasingBetweenTwoCrossingsRemovesOnlyThatStretch() {
        val after = erase(content, 90f, 45f, 90f, 55f)
        val pieces = after.strokes.filter { it.id !in setOf("left", "right") }
        assertEquals(2, pieces.size)
        assertEquals("across", pieces[0].id)
        assertNear(20f, span(pieces[0]).first); assertNear(60f, span(pieces[0]).second, .01f)
        assertNear(120f, span(pieces[1]).first, .01f); assertNear(180f, span(pieces[1]).second)
        pieces.forEach { piece -> (0 until piece.pointCount).forEach { assertNear(50f, py(piece, it), .01f) } }
        assertSame(left, after.strokes.single { it.id == "left" })
        assertSame(right, after.strokes.single { it.id == "right" })
    }

    @Test fun erasingBeyondTheLastCrossingCutsBackToIt() {
        val after = erase(content, 30f, 45f, 30f, 55f)
        val rest = after.strokes.single { it.id == "across" }
        assertNear(60f, span(rest).first, .01f); assertNear(180f, span(rest).second)
        assertEquals("the middle point and the other crossing stay", 4, rest.pointCount)
    }

    @Test fun aLineWithoutCrossingsIsErasedWhole() {
        val alone = VectorLayerContent(listOf(across))
        assertTrue(erase(alone, 90f, 45f, 90f, 55f).strokes.isEmpty())
    }

    @Test fun erasingEachStretchInTurnLeavesNothingOfTheLine() {
        var after = erase(content, 30f, 45f, 30f, 55f)
        after = erase(after, 90f, 45f, 90f, 55f)
        after = erase(after, 150f, 45f, 150f, 55f)
        assertEquals(listOf("left", "right"), after.strokes.map { it.id })
    }

    @Test fun theVerticalLinesAreCutAtTheirCrossingToo() {
        val after = erase(content, 55f, 20f, 65f, 20f)
        val lower = after.strokes.single { it.id == "left" }
        assertEquals(3, after.strokes.size)
        assertNear(50f, py(lower, 0), .01f); assertNear(90f, py(lower, lower.pointCount - 1))
        assertSame(across, after.strokes.single { it.id == "across" })
    }

    @Test fun anEraserThatTouchesNothingChangesNothing() {
        val after = erase(content, 90f, 80f, 100f, 80f)
        assertEquals(content.strokes, after.strokes)
        after.strokes.zip(content.strokes).forEach { (a, b) -> assertSame(b, a) }
    }

    @Test fun aDotUnderTheEraserIsRemoved() {
        val dot = line(90f, 80f)
        assertEquals(content.strokes, erase(VectorLayerContent(content.strokes + dot), 88f, 80f, 92f, 80f).strokes)
    }

    @Test fun referAllLayersStopsAtLinesOnOtherLayers() {
        // The crossing lines live on another layer: alone, the line goes whole; referring to them, only the stretch.
        val own = VectorLayerContent(listOf(across))
        assertTrue(erase(own, 90f, 45f, 90f, 55f).strokes.isEmpty())
        val after = VectorGeometry.erase(own, listOf(90f, 45f, 90f, 55f), 3f, VectorEraseMode.UP_TO_INTERSECTION, frame, others = listOf(left, right))
        assertEquals(2, after.strokes.size)
        assertNear(60f, span(after.strokes[0]).second, .01f); assertNear(120f, span(after.strokes[1]).first, .01f)
    }
}
