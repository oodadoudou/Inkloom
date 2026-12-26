package app.inkloom.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerDrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Holding a layer's small picture shows it large; the same hold turns into a drag once it moves. */
class LayerPeekTest {
    private val picked = mutableListOf<String>()
    private val moved = mutableListOf<LayerDrop>()
    private val drag = LayerPanelDrag().apply {
        val layers = listOf("a", "b", "c").map { InkLayer(id = it, name = it) }
        page = { InkPage(layers = layers) }
        selection = { "a" to emptySet() }
        pick = { picked += it }; commit = { _, _, drop -> moved += drop }
        viewport = Rect(0f, 0f, 200f, 300f); slop = 10f
        listOf("c", "b", "a").forEachIndexed { row, id ->
            rows[id] = Rect(0f, row * 100f, 200f, row * 100f + 100f); pictures[id] = Rect(20f, row * 100f + 20f, 80f, row * 100f + 80f)
        }
    }

    @Test fun holdingThePictureOnlyShowsIt() {
        drag.start(Offset(50f, 150f))
        assertEquals("b", drag.peek)
        drag.move(Offset(54f, 153f)); drag.locate()
        assertEquals("b", drag.peek)
        drag.finish()
        assertNull(drag.peek)
        assertTrue(picked.isEmpty()); assertTrue(moved.isEmpty())
    }

    @Test fun movingOnDragsTheLayer() {
        drag.start(Offset(50f, 150f))
        drag.move(Offset(50f, 20f))
        assertNull(drag.peek)
        assertEquals(listOf("b"), picked)
        assertNotNull(drag.drop)
        drag.finish()
        assertEquals("c", moved.single().targetId)
    }

    @Test fun holdingTheNameDragsAsBefore() {
        drag.start(Offset(150f, 150f))
        assertNull(drag.peek)
        assertEquals("b", drag.origin); assertEquals(listOf("b"), picked)
    }
}
