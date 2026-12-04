package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicMarksTest {
    // 1 mm is 1 px at 25.4 dpi: the page is 110 × 210 px with a 5 px bleed.
    private val setup = ComicSetup(100f, 200f, 5f, ComicMargins(top = 10f, bottom = 20f, inner = 15f, outer = 5f))
    private val page = InkPage(id = "p1", title = "Page 1", width = 110f, height = 210f, dpi = 25.4f)
    private val document = InkDocument(title = "Comic", pages = listOf(page), comic = setup)

    @Test fun `the inner border is centred on the page and moved by its offset`() {
        val moved = setup.copy(innerBorder = ComicInnerBorder(60f, 150f, offsetX = 4f, offsetY = -6f))
        val inner = ComicPageLayout.frames(moved, page, 0).inner!!
        assertEquals(25f + 4f, inner.left, 1e-3f)
        assertEquals(30f - 6f, inner.top, 1e-3f)
        assertEquals(60f, inner.width, 1e-3f)
        assertEquals(150f, inner.height, 1e-3f)
    }

    @Test fun `crop marks run from each trim corner out to the bleed edge`() {
        val marks = ComicPageLayout.cropMarks(ComicPageLayout.frames(setup, page, 0))
        assertEquals(8, marks.size)
        // Top left: along the top trim line from the page edge, and down the left trim line from the top.
        assertTrue(marks.any { it.toList() == listOf(0f, 5f, 5f, 5f) })
        assertTrue(marks.any { it.toList() == listOf(5f, 0f, 5f, 5f) })
    }

    @Test fun `View Crop marks and Safety margin off hide every page mark, on show them all`() {
        val off = app.inkloom.settings.ViewSnapSettings(cropMarksInnerBorder = false, safetyMargin = false)
        assertNull(ComicPageLayout.guides(document, page, off.comicMarks))
        // Safety margin is its own View switch, as in CSP.
        val safetyOnly = app.inkloom.settings.ViewSnapSettings(cropMarksInnerBorder = false)
        assertEquals(ComicMarks.NONE.copy(safetyMargin = true), ComicPageLayout.guides(document, page, safetyOnly.comicMarks)!!.shown)
        assertEquals(ComicMarks(), ComicPageLayout.guides(document, page, app.inkloom.settings.ViewSnapSettings().comicMarks)!!.shown)
    }

    @Test fun `exports draw the marks only when asked`() {
        assertSame(page, ComicPageMarks.stamped(document, page, ComicMarks.NONE))
        val stamped = ComicPageMarks.stamped(document, page, ComicMarks.NONE.copy(cropMarks = true, safetyMargin = true))
        assertEquals(ComicPageMarks.LAYER_ID, stamped.layers.last().id)
        assertEquals(9, stamped.elements.count { it.layerId == ComicPageMarks.LAYER_ID })
    }

    @Test fun `an inner border larger than the page is refused`() {
        assertEquals(ComicSetupProblem.INNER_BORDER, setup.copy(innerBorder = ComicInnerBorder(200f, 100f)).problem())
    }
}
