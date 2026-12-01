package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectClipboardTest {
    private val page = InkPage(width = 1000f, height = 1000f, layers = listOf(InkLayer(id = "ink", name = "Ink"), InkLayer(id = "words", name = "Words")))

    @Test fun `a copied balloon pastes with its text inside it, both new`() {
        val text = PageElement.Text(x = .2f, y = .2f, text = "Hi", layerId = "words")
        val balloon = PageElement.Balloon(x = .1f, y = .1f, width = 400f, height = 300f, layerId = "ink", textId = text.id)
        val withBoth = page.copy(elements = listOf(balloon, text))

        val copied = ObjectClipboard.copied(withBoth, balloon.id)!!
        val pasted = ObjectClipboard.pasted(copied.elements, withBoth, activeLayerId = "ink")

        assertEquals(2, pasted.size)
        val newBalloon = pasted.filterIsInstance<PageElement.Balloon>().single()
        val newText = pasted.filterIsInstance<PageElement.Text>().single()
        assertNotEquals(balloon.id, newBalloon.id)
        assertNotEquals(text.id, newText.id)
        assertEquals(newText.id, newBalloon.textId)
        assertEquals("words", newText.layerId)
    }

    @Test fun `an object whose layer is gone or locked pastes on the editing layer`() {
        val shape = PageElement.Shape(x = .1f, y = .1f, width = 100f, height = 100f, layerId = "elsewhere")
        val locked = page.copy(layers = page.layers.map { if (it.id == "words") it.copy(locked = true) else it })
        val text = PageElement.Text(x = .2f, y = .2f, text = "Hi", layerId = "words")

        val pasted = ObjectClipboard.pasted(listOf(shape, text), locked, activeLayerId = "ink")

        assertTrue(pasted.all { it.layerId == "ink" })
    }

    @Test fun `pasted vector lines are new lines beside the originals`() {
        val line = VectorStroke(points = listOf(.1f, .2f, 1f, .3f, .4f, .5f), colorArgb = 0xFF000000.toInt(), diameter = 2f)
        val content = VectorLayerContent(listOf(line))

        val (pasted, ids) = VectorLineClipboard.pasted(content, listOf(line), .03f, .03f)

        assertEquals(2, pasted.strokes.size)
        assertEquals(line, pasted.strokes.first())
        val copy = pasted.strokes.last()
        assertEquals(setOf(copy.id), ids)
        assertNotEquals(line.id, copy.id)
        assertEquals(listOf(.13f, .23f, 1f, .33f, .43f, .5f), copy.points.map { Math.round(it * 100) / 100f })
    }
}
