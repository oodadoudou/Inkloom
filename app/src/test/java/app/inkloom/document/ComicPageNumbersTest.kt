package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicPageNumbersTest {
    private val setup = ComicSetup(100f, 200f, 5f, ComicMargins(top = 10f, bottom = 20f, inner = 15f, outer = 5f))
    private fun page(n: Int) = InkPage(id = "p$n", title = "Page $n", width = 110f, height = 210f, dpi = 25.4f)
    private val document = InkDocument(title = "Comic", pages = listOf(page(1), page(2)), comic = setup)

    @Test fun exportPagesGetTheirNumberAsTopTextOnALayerOfItsOwn() {
        val source = document.pages[1]
        val stamped = ComicPageNumbers.stamped(document, source)
        val layer = stamped.layers.last()
        assertEquals(ComicPageNumbers.LAYER_ID, layer.id)
        assertTrue(layer.locked)
        val text = stamped.elements.single() as PageElement.Text
        assertEquals(ComicPageNumbers.LAYER_ID, text.layerId)
        assertEquals("2", text.text)
        // Page 2 is a left-hand page: outer number on the left, starting at the safe area's left edge (10 mm).
        assertEquals(InkTextAlignment.START, text.alignment)
        assertEquals(10f / 110f, text.x, 1e-4f)
        val size = ComicPageLayout.ptToPx(9f, 25.4f)
        assertEquals(size, text.textSize, 1e-4f)
        // Baseline (box top + size) sits .35 em below the margin's middle (195).
        assertEquals(195f + .35f * size, text.y * 210f + size, 1e-3f)
        assertEquals("the stored page is untouched", 0, source.elements.size)
    }

    @Test fun rightHandPagesAlignTheBoxEndToTheNumberPosition() {
        val text = ComicPageNumbers.stamped(document, document.pages[0]).elements.single() as PageElement.Text
        assertEquals(InkTextAlignment.END, text.alignment)
        assertEquals(100f, text.x * 110f + text.width, 1e-3f)
    }

    @Test fun stampingTwiceKeepsOneNumber() {
        val once = ComicPageNumbers.stamped(document, document.pages[0])
        val twice = ComicPageNumbers.stamped(document.copy(pages = listOf(once, document.pages[1])), once)
        assertEquals(1, twice.elements.size)
        assertEquals(1, twice.layers.count { it.id == ComicPageNumbers.LAYER_ID })
    }

    @Test fun pagesWithoutNumbersAreUnchanged() {
        val page = document.pages[0]
        assertSame(page, ComicPageNumbers.stamped(document.copy(comic = null), page))
        assertSame(page, ComicPageNumbers.stamped(document.copy(comic = setup.copy(numbers = PageNumbering(show = false))), page))
        assertSame(page, ComicPageNumbers.stamped(document.copy(kind = DocumentKind.PIXEL), page))
        val stranger = page(9)
        assertSame(stranger, ComicPageNumbers.stamped(document, stranger))
    }
}
