package app.inkloom.ui

import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorLineShape
import app.inkloom.settings.ObjectSelectionMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ObjectAreaTargetTest {
    @Test fun controlPointsPickedByAreaMoveTogether() {
        val a = dense(20f, 30f, 180f, 30f, id = "a"); val b = dense(20f, 70f, 180f, 70f, id = "b")
        val content = VectorLayerContent(listOf(a, b))
        // A rectangle round the left ends of both lines.
        val picked = VectorAreaPoints.inRectangle(content, frame, 10f, 20f, 30f, 80f)
        assertEquals(2, picked.size)
        assertEquals(setOf("a", "b"), VectorAreaPoints.lines(content, frame, picked))
        val moved = VectorAreaPoints.moved(content, frame, setOf("a", "b"), VectorAreaPoints.positions(picked), 0f, 10f)
        moved.strokes.forEach { stroke ->
            val ends = VectorLineShape.controlPoints(stroke, frame).map { px(stroke, it) to py(stroke, it) }
            val original = if (stroke.id == "a") 30f else 70f
            assertTrue("the left end moved down", ends.any { (x, y) -> abs(x - 20f) < .5f && abs(y - original - 10f) < .5f })
            assertTrue("the right end stayed", ends.any { (x, y) -> abs(x - 180f) < .5f && abs(y - original) < .5f })
        }
    }

    @Test fun layersPickedByAreaFollowTheSelectionMode() {
        assertEquals(listOf("b", "c"), ObjectAreaLayers.selected(ObjectSelectionMode.NEW, setOf("a"), listOf("b", "c"), false))
        assertEquals(listOf("b", "a"), ObjectAreaLayers.selected(ObjectSelectionMode.ADD, setOf("a"), listOf("b"), false))
        assertEquals(listOf("c"), ObjectAreaLayers.selected(ObjectSelectionMode.REMOVE, setOf("a", "c"), listOf("a"), false))
    }
}
