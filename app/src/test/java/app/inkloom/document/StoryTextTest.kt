package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryTextTest {
    private fun text(id: String, x: Float, y: Float, width: Float = 200f, height: Float = 100f) =
        PageElement.Text(id = id, x = x, y = y, width = width, height = height, text = id)

    private val page = InkPage(width = 1000f, height = 1000f, elements = listOf(
        text("bottom", .1f, .8f),
        text("topRight", .7f, .1f),
        text("topLeft", .1f, .12f),
        text("middle", .4f, .45f),
    ))

    @Test fun leftBoundBooksReadRowsLeftToRight() {
        val order = StoryText.readingOrder(page.elements.filterIsInstance<PageElement.Text>(), page.width, page.height, rightToLeft = false)
        assertEquals(listOf("topLeft", "topRight", "middle", "bottom"), order.map { it.id })
    }

    @Test fun rightBoundBooksReadRowsRightToLeft() {
        val order = StoryText.readingOrder(page.elements.filterIsInstance<PageElement.Text>(), page.width, page.height, rightToLeft = true)
        assertEquals(listOf("topRight", "topLeft", "middle", "bottom"), order.map { it.id })
    }

    @Test fun pagesListEveryTextInPageOrderWithTheirNumbers() {
        val second = InkPage(width = 1000f, height = 1000f, customNumber = "ii", elements = listOf(text("only", .5f, .5f)))
        val document = InkDocument(title = "Book", pages = listOf(page, second, InkPage()))
        val story = StoryText.pages(document)
        assertEquals(listOf("1", "ii", "3"), story.map { it.number })
        assertEquals(listOf(4, 1, 0), story.map { it.lines.size })
        assertTrue(StoryText.rightToLeft(document.copy(comic = ComicPresets.all.first().setup.copy(binding = ComicBinding.RIGHT))))
    }

    @Test fun newLinesStackInsideThePageOnAUsableLayer() {
        val document = InkDocument(title = "Book", pages = listOf(page))
        val first = requireNotNull(StoryText.newText(document, 0, "Hello", 0))
        val second = requireNotNull(StoryText.newText(document, 0, "Again", 1))
        assertEquals(LayerIds.INK, first.layerId)
        assertTrue(second.y > first.y)
        assertTrue(first.x in 0f..1f && first.y in 0f..1f)
        assertNull(StoryText.newText(document, 3, "Nowhere", 0))
    }

    @Test fun comicLinesStartAtTheSafeAreaOnTheReadingSide() {
        val setup = ComicPresets.all.first().setup
        val (width, height) = ComicPageLayout.pageSize(setup, 350f)
        val comicPage = InkPage(width = width.toFloat(), height = height.toFloat(), dpi = 350f)
        val left = InkDocument(title = "Comic", pages = listOf(comicPage), comic = setup)
        val right = left.copy(comic = setup.copy(binding = ComicBinding.RIGHT))
        val safeLeft = ComicPageLayout.frames(setup, comicPage, 0).safe
        val ltr = requireNotNull(StoryText.newText(left, 0, "a", 0))
        assertEquals(safeLeft.left / width, ltr.x, .001f)
        assertEquals(safeLeft.top / height, ltr.y, .001f)
        val safeRight = ComicPageLayout.frames(right.comic!!, comicPage, 0).safe
        val rtl = requireNotNull(StoryText.newText(right, 0, "a", 0))
        assertEquals((safeRight.right - rtl.width) / width, rtl.x, .001f)
    }

    @Test fun editsRewriteChangedTextAndAddNonBlankLines() {
        val document = InkDocument(title = "Book", pages = listOf(page, InkPage()))
        val upserts = StoryText.upserts(document, StoryEdits(
            texts = mapOf("middle" to "Changed", "bottom" to "bottom"),
            added = mapOf(1 to listOf("  New line ", " "), 7 to listOf("lost")),
        ))
        assertEquals(listOf(page.id to "Changed", document.pages[1].id to "New line"), upserts.map { (pageId, text) -> pageId to text.text })
        assertEquals("middle", upserts.first().second.id)
    }

    @Test fun aStoryEditKeepsEachCharacterStyleOnItsOwnLetters() {
        val red = 0xFFFF0000
        val styled = PageElement.Text(id = "styled", x = .1f, y = .1f, text = "Hello World", styles = listOf(TextStyleSpan(6, 11, colorArgb = red)))
        val document = InkDocument(title = "Book", pages = listOf(InkPage(id = "p", elements = listOf(styled))))

        val written = StoryText.upserts(document, StoryEdits(texts = mapOf("styled" to "Hi World"))).single().second

        assertEquals(listOf(TextStyleSpan(3, 8, colorArgb = red)), written.styles)
    }

    @Test fun lockedOrHiddenLayersNeverReceiveNewText() {
        val locked = page.copy(layers = page.layers.map { it.copy(locked = true) })
        assertNull(StoryText.textLayerId(locked))
    }

    @Test fun aComicsCoversAreNotCountedInItsPageNumbers() {
        val setup = ComicSetup(100f, 200f, 5f, ComicMargins(10f, 20f, 15f, 5f), cover = ComicCover(CoverLayout.SEPARATE))
        fun body(id: String) = InkPage(id = id, width = 110f, height = 210f, dpi = 25.4f)
        val book = InkDocument(title = "Book", comic = setup, pages = listOf(
            body("front").copy(cover = CoverPage.FRONT), body("one"), body("two"), body("back").copy(cover = CoverPage.BACK)))
        assertEquals(listOf("1", "2"), StoryText.pages(book).filter { it.page.cover == null }.map { it.number })
    }
}
