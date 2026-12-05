package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpreadFacingTest {
    private fun page(id: String) = InkPage(id = id, width = 1000f, height = 1400f)

    @Test fun onlyFacingBodyPagesCombine() {
        // Left-bound, first page on the right: openings are [–, 1], [2, 3], [4, 5].
        val book = InkDocument(title = "Book", pages = listOf(page("p1"), page("p2"), page("p3"), page("p4")))
        assertEquals(SpreadProblem.NOT_FACING, PageSpreads.combineProblem(book, "p1", "p2"))
        assertNull(PageSpreads.partner(book, "p1"))
        assertNull(PageSpreads.combineProblem(book, "p2", "p3"))
        assertEquals("p3", PageSpreads.partner(book, "p2"))
        val withCover = book.copy(pages = listOf(page("front").copy(cover = CoverPage.FRONT), page("inside").copy(cover = CoverPage.INSIDE_FRONT)) + book.pages)
        assertEquals(SpreadProblem.COVER, PageSpreads.combineProblem(withCover, "inside", "p1"))
    }
}
