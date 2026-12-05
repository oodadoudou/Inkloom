package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ComicCoversTest {
    // 1 mm is 1 px at 25.4 dpi.
    private val setup = ComicSetup(100f, 200f, 5f, ComicMargins(10f, 20f, 15f, 5f))
    private fun page(n: Int) = InkPage(id = "p$n", title = "Page $n", width = 110f, height = 210f, dpi = 25.4f)
    private val book = InkDocument(title = "Book", pages = List(4) { page(it + 1) }, comic = setup)
    private fun blank(title: String, role: CoverPage) = InkPage(id = role.name, title = title)

    @Test fun `a spread cover adds the cover with its spine and the inside covers around the body`() {
        val withCover = setup.copy(cover = ComicCover(CoverLayout.SPREAD, specifySpine = true, spineWidth = 8f))
        val pages = ComicCovers.applied(book.copy(comic = withCover), withCover, 25.4f, ::blank)
        assertEquals(listOf(CoverPage.SPREAD, CoverPage.INSIDE_FRONT, null, null, null, null, CoverPage.INSIDE_BACK), pages.map { it.cover })
        // Back cover, spine and front cover, with the bleed round them.
        assertEquals(2 * 100f + 8f + 2 * 5f, pages.first().width)
        assertEquals(true, pages.first().spread)
        val covers = ComicCovers.bookCovers(pages)
        assertEquals(BookCoverPages(cover = 0, insideFront = 1, insideBack = 6), covers)
    }

    @Test fun `separate covers put the back cover last, and turning covers off makes them body pages`() {
        val separate = setup.copy(cover = ComicCover(CoverLayout.SEPARATE))
        val pages = ComicCovers.applied(book.copy(comic = separate), separate, 25.4f, ::blank)
        assertEquals(CoverPage.FRONT, pages.first().cover)
        assertEquals(CoverPage.BACK, pages.last().cover)
        val off = ComicCovers.applied(book.copy(pages = pages), setup, 25.4f, ::blank)
        assertEquals(8, off.size)
        assertEquals(true, off.all { it.cover == null })
    }

    @Test fun `covers carry no folio and the body pages count from the first body page`() {
        val pages = listOf(page(0).copy(id = "front", cover = CoverPage.FRONT)) + book.pages
        val document = book.copy(pages = pages)
        assertNull(ComicPageLayout.bodySlot(document, 0))
        assertEquals(0, ComicPageLayout.bodySlot(document, 1))
        assertSame(pages.first(), ComicPageNumbers.stamped(document, pages.first()))
        val numbered = setup.copy(numbers = PageNumbering(prefix = "- ", suffix = " -"))
        assertEquals("- 3 -", ComicPageLayout.numberText(numbered, 2, null))
    }

    @Test fun `a blind folio sits low in the gutter`() {
        val blind = setup.copy(numbers = PageNumbering(blind = true))
        val frames = ComicPageLayout.frames(blind, 110f, 210f, 25.4f, leftPage = true)
        val mark = ComicPageLayout.pageNumber(blind, frames, 25.4f, 0, null)!!
        // A left page's gutter is its right trim edge.
        assertEquals(frames.trim.right - 3f, mark.x, 1e-3f)
        assertEquals(frames.trim.bottom - 3f, mark.centerY, 1e-3f)
    }

    @Test fun `story information prints the filled fields and the page number`() {
        val story = StoryInformation(show = true, storyName = "Moon", episode = "3", author = "A. Writer")
        assertEquals("Moon  3  A. Writer  12", story.text("12"))
    }

    @Test fun `making a plain file a comic sizes its pages for the comic`() {
        assertEquals(true, ComicCovers.resizes(null, setup))
        assertEquals(false, ComicCovers.resizes(setup, null))
        assertEquals(false, ComicCovers.resizes(setup, setup.copy(binding = ComicBinding.RIGHT)))
    }

    @Test fun `switching between a spread cover and separate covers rebuilds the covers in place`() {
        val spreadSetup = setup.copy(cover = ComicCover(CoverLayout.SPREAD, specifySpine = true, spineWidth = 8f))
        val separateSetup = setup.copy(cover = ComicCover(CoverLayout.SEPARATE))
        val spread = ComicCovers.applied(book.copy(comic = spreadSetup), spreadSetup, 25.4f, ::blank)
        val document = book.copy(comic = spreadSetup, pages = spread)
        assertEquals(true, ComicCovers.relayouts(document, spreadSetup, separateSetup))
        assertEquals(false, ComicCovers.relayouts(document, spreadSetup, spreadSetup.copy(bleed = 4f)))
        // Each half is a whole cover with its bleed from its outer edge; the 8 mm spine is left out.
        val (left, right) = ComicCovers.coverHalves(spreadSetup, 25.4f, spread.first().width)
        assertEquals(110f / 218f, left.right, 1e-4f)
        assertEquals(1f - 110f / 218f, right.left, 1e-4f)
        // A left-bound book shows the front cover on the right; it takes the spread's place, the back follows the inside back cover.
        assertEquals(true, ComicCovers.frontOnRight(document))
        val separate = ComicCovers.separated(spread, "SPREAD", page(9).copy(id = "SPREAD"), page(10).copy(id = "back"))
        assertEquals(listOf(CoverPage.FRONT, CoverPage.INSIDE_FRONT, null, null, null, null, CoverPage.INSIDE_BACK, CoverPage.BACK), separate.map { it.cover })
        // Back again: the front and back join into one spread cover with the spine, in the front's place.
        assertEquals(2 * 110f - 2 * 5f + 8f, ComicCovers.joinedWidth(separate.first(), separate.last(), separateSetup, spreadSetup, 4))
        val joined = ComicCovers.joined(separate, "SPREAD", "back", separate.first())
        assertEquals(listOf(CoverPage.SPREAD, CoverPage.INSIDE_FRONT, null, null, null, null, CoverPage.INSIDE_BACK), joined.map { it.cover })
        assertEquals(true, joined.first().spread)
    }

    @Test fun `covers stay at the ends when pages are added after the back cover, moved past a cover or a cover is copied`() {
        val covers = listOf(CoverPage.FRONT, CoverPage.INSIDE_FRONT, null, null, CoverPage.INSIDE_BACK, CoverPage.BACK)
        val pages = covers.mapIndexed { i, role -> page(i).copy(cover = role) }
        // A page from a template added after the back cover goes before the inside back cover.
        val added = ComicCovers.ordered(pages + page(9))
        assertEquals(listOf("p0", "p1", "p2", "p3", "p9", "p4", "p5"), added.map { it.id })
        // A body page moved in front of the cover goes back to the first body place.
        val moved = ComicCovers.ordered(listOf(pages[3]) + pages.filterNot { it.id == "p3" })
        assertEquals(listOf("p0", "p1", "p3", "p2", "p4", "p5"), moved.map { it.id })
        // A copy of the front cover is a body page, after the inside cover.
        val copied = ComicCovers.ordered(listOf(pages[0], pages[0].copy(id = "copy")) + pages.drop(1))
        assertEquals(listOf("p0", "p1", "copy", "p2", "p3", "p4", "p5"), copied.map { it.id })
        assertNull(copied.first { it.id == "copy" }.cover)
        assertSame(pages, ComicCovers.ordered(pages))
    }

    @Test fun `the spread cover follows the spine its body pages need when pages are added`() {
        // An estimated spine: a tenth of a millimetre per two body pages, here 254 dpi so 1 mm is 10 px.
        val spreadSetup = setup.copy(cover = ComicCover(CoverLayout.SPREAD))
        val bodies = List(20) { page(it).copy(dpi = 254f) }
        val (width, height) = ComicPageLayout.coverSpreadSize(spreadSetup, 254f, 20)
        val cover = page(99).copy(id = "cover", cover = CoverPage.SPREAD, spread = true, width = width.toFloat(), height = height.toFloat(), dpi = 254f)
        val before = book.copy(comic = spreadSetup, pages = listOf(cover) + bodies)
        val after = before.copy(pages = before.pages + List(20) { page(100 + it).copy(dpi = 254f) })
        assertEquals(true, ComicCovers.spineMoves(before, after))
        assertEquals(false, ComicCovers.spineMoves(before, before.copy(pages = before.pages.reversed())))
        // A spine set by hand stays as set.
        val fixed = spreadSetup.copy(cover = ComicCover(CoverLayout.SPREAD, specifySpine = true))
        assertEquals(false, ComicCovers.spineMoves(before.copy(comic = fixed), after.copy(comic = fixed)))
    }
}
