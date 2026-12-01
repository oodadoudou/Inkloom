package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class BookFollowsTheBookTest {
    private fun page(index: Int, half: SpreadHalf? = null) = BookFace.Page(index, half)

    @Test fun theFirstPageFallsWhereTheBooksSetupPutsIt() {
        // Left-bound, first page on the right: page 1 is alone on the right of the first opening.
        val right = BookLayout.leaves(List(3) { false }, cover = false, binding = BookBinding.LEFT, firstPageLeft = false)
        assertEquals(page(0), right.first().front)
        // Left-bound, first page on the left: a blank right face comes first.
        val left = BookLayout.leaves(List(3) { false }, cover = false, binding = BookBinding.LEFT, firstPageLeft = true)
        assertEquals(BookLeaf(BookFace.Blank, page(0)), left.first())
        // Right-bound (manga) with the first page on the left, as such books start.
        val manga = BookLayout.leaves(List(3) { false }, cover = false, binding = BookBinding.RIGHT, firstPageLeft = true)
        assertEquals(page(0), manga.first().front)
    }

    @Test fun aSpreadLiesAcrossBothFacesOfOneOpening() {
        val leaves = BookLayout.leaves(listOf(false, true, false), cover = false, binding = BookBinding.LEFT, firstPageLeft = false)
        assertEquals(page(1, SpreadHalf.LEFT) to page(1, SpreadHalf.RIGHT), BookLayout.opening(leaves, 1))
        assertEquals(listOf(1), BookLayout.pagesAt(leaves, 1))
        assertEquals(1, BookLayout.turnedFor(leaves, 1))
        // A spread that would straddle two openings gets a blank page before it.
        val straddling = BookLayout.leaves(listOf(true, false), cover = false, binding = BookBinding.LEFT, firstPageLeft = false)
        assertEquals(BookFace.Blank to page(0, SpreadHalf.LEFT), straddling.first().front to straddling.first().back)
        // Right-bound, the half that lies on the right comes first.
        val manga = BookLayout.leaves(listOf(false, true), cover = false, binding = BookBinding.RIGHT, firstPageLeft = true)
        assertEquals(page(1, SpreadHalf.RIGHT) to page(1, SpreadHalf.LEFT), BookLayout.opening(manga, 1))
    }

    @Test fun theBooksCoverPagesGoOutsideAndInside() {
        // The layout takes a book's cover pages, ready for when books have them.
        val spreads = List(6) { false }
        val covers = BookCoverPages(cover = 0, insideFront = 1, insideBack = 4, back = 5)
        val leaves = BookLayout.leaves(spreads, cover = true, binding = BookBinding.LEFT, firstPageLeft = false, coverPages = covers)
        assertEquals(BookLeaf(page(0), page(1)), leaves.first())
        assertEquals(BookLeaf(page(4), page(5)), leaves.last())
        assertEquals(listOf(2, 3), leaves.drop(1).dropLast(1).flatMap { listOf(it.front, it.back) }.filterIsInstance<BookFace.Page>().map { it.index })
        // A cover page with a spine is a spread: back cover and front cover side by side.
        val wide = listOf(true) + List(4) { false }
        val book = BookLayout.leaves(wide, cover = true, binding = BookBinding.LEFT, firstPageLeft = false, coverPages = BookCoverPages(cover = 0))
        assertEquals(page(0, SpreadHalf.RIGHT), book.first().front)
        assertEquals(page(0, SpreadHalf.LEFT), book.last().back)
        // Without cover pages the covers stay plain.
        val plain = BookLayout.leaves(spreads, cover = true, binding = BookBinding.LEFT, firstPageLeft = false)
        assertEquals(BookLeaf(BookFace.FrontCover, BookFace.InsideCover), plain.first())
        assertEquals(BookLeaf(BookFace.InsideCover, BookFace.BackCover), plain.last())
    }

    @Test fun aPageIsDraggedOverFromItsOuterEdge() {
        assertEquals(1, BookPageDrag.direction(BookBinding.LEFT, 950f, 1000f))
        assertEquals(-1, BookPageDrag.direction(BookBinding.LEFT, 40f, 1000f))
        assertEquals(0, BookPageDrag.direction(BookBinding.LEFT, 500f, 1000f))
        assertEquals(-1, BookPageDrag.direction(BookBinding.RIGHT, 950f, 1000f))
        assertEquals(.6f, BookPageDrag.progress(-300f, fromRight = true, width = 1000f), .001f)
        assertEquals(4, BookPageDrag.landed(3, 1, .6f))
        assertEquals(3, BookPageDrag.landed(3, 1, .4f))
    }
}
