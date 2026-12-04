package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicLeftoversTest {
    // 100 × 200 mm finish, 5 mm bleed, one pixel per millimetre, on a 120 × 220 page (5 mm past the bleed).
    private val setup = ComicSetup(100f, 200f, 5f, ComicMargins(top = 10f, bottom = 10f, inner = 10f, outer = 10f))
    private val page = InkPage(id = "p1", title = "Page 1", width = 120f, height = 220f, dpi = 25.4f)
    private val document = InkDocument(title = "Comic", pages = listOf(page), comic = setup)

    @Test fun `export range crops the page to the crop marks or the bleed`() {
        val trim = ExportRanges.cropped(document, page, ExportRange.CROP_MARKS).crop!!
        assertEquals(10f / 120f, trim.left, 1e-4f); assertEquals(110f / 120f, trim.right, 1e-4f)
        assertEquals(10f / 220f, trim.top, 1e-4f); assertEquals(210f / 220f, trim.bottom, 1e-4f)
        val bleed = ExportRanges.cropped(document, page, ExportRange.BLEED).crop!!
        assertEquals(5f / 120f, bleed.left, 1e-4f); assertEquals(215f / 220f, bleed.bottom, 1e-4f)
        assertEquals(page, ExportRanges.cropped(document, page, ExportRange.PAGE))
        // Not a comic: nothing to crop to.
        assertEquals(page, ExportRanges.cropped(document.copy(comic = null), page, ExportRange.CROP_MARKS))
    }

    @Test fun `batch output carries the export range`() {
        val out = PageOutput.pages(document, PageOutputOptions(crop = ExportRange.CROP_MARKS))
        assertEquals(10f / 120f, out.single().crop!!.left, 1e-4f)
    }

    @Test fun `fit to side direction divides a slanted frame along its slant`() {
        // A frame whose right side leans: top-right at x 600, bottom-right at x 800.
        val frame = ComicFrame("f", listOf(.1f, .1f, .6f, .1f, .8f, .9f, .1f, .9f))
        val cells = FrameGeometry.divideFitted(frame, 2, 1, 20f, 0f, 1000f, 1000f)
        assertEquals(2, cells.size)
        val right = cells[1]
        // The second cell keeps the frame's slanted right side.
        assertEquals(.6f, right.x(1), 1e-4f); assertEquals(.8f, right.x(2), 1e-4f)
        // Its left side leans too, rather than being upright.
        assertTrue(right.x(3) - right.x(0) > .05f)
        // The gutter between the cells is its full width along the top and the bottom.
        assertEquals(20f, (right.x(0) - cells[0].x(1)) * 1000f, .5f)
        assertEquals(20f, (right.x(3) - cells[0].x(2)) * 1000f, .5f)
    }

    @Test fun `the side triangle meets the frame across the gutter`() {
        val left = FrameGeometry.rectangle(.1f, .1f, .49f, .9f).copy(id = "l")
        val right = FrameGeometry.rectangle(.51f, .1f, .9f, .9f).copy(id = "r")
        // Corner 1 to corner 2 is the right side of the left frame.
        val joined = FrameCornerEdit.extendedToEdge(listOf(left, right), "l", 1, 1000f, 1000f).first { it.id == "l" }
        assertEquals(.51f, (0 until joined.count).maxOf { joined.x(it) }, 1e-4f)
        // With nothing beyond, it still goes to the page edge.
        val alone = FrameCornerEdit.extendedToEdge(listOf(left), "l", 1, 1000f, 1000f).single()
        assertEquals(1f, (0 until alone.count).maxOf { alone.x(it) }, 1e-4f)
    }
}
