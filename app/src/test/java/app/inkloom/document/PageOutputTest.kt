package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageOutputTest {
    private val setup = ComicSetup(100f, 200f, 5f, ComicMargins(10f, 20f, 15f, 5f))
    private fun page(id: String, cover: CoverPage? = null) = InkPage(id = id, width = 110f, height = 210f, dpi = 25.4f, cover = cover,
        elements = listOf(PageElement.Text(id = "t-$id", x = .3f, y = .3f, text = "Hi $id")))
    private val book = InkDocument(title = "Book", comic = setup,
        pages = listOf(page("front", CoverPage.FRONT), page("a"), page("b"), page("back", CoverPage.BACK)))

    @Test fun `batch export picks every page, only the covers or only the body pages`() {
        fun ids(range: PageRange) = PageOutput.pages(book, PageOutputOptions(range = range)).map { it.id }
        assertEquals(listOf("front", "a", "b", "back"), ids(PageRange.ALL))
        assertEquals(listOf("front", "back"), ids(PageRange.COVERS))
        assertEquals(listOf("a", "b"), ids(PageRange.BODY))
    }

    @Test fun `output image leaves out text and adds folio and story information as asked`() {
        val story = book.copy(comic = setup.copy(story = StoryInformation(show = true, storyName = "Moon")))
        val bare = PageOutput.pages(story, PageOutputOptions(range = PageRange.BODY, text = false, folio = false)).first()
        assertTrue(bare.elements.none { it is PageElement.Text })
        val full = PageOutput.pages(story, PageOutputOptions(range = PageRange.BODY, storyInformation = true)).first()
        assertTrue(full.layers.any { it.id == ComicPageNumbers.LAYER_ID })
        assertTrue(full.layers.any { it.id == ComicPageNumbers.STORY_LAYER_ID })
    }

    @Test fun `files take the prefix and a page number`() {
        assertEquals("Moon_001.png", PageOutput.fileName("Moon_", 0, 4, "png"))
        assertEquals("002.jpg", PageOutput.fileName("", 1, 4, "jpg"))
    }

    @Test fun `find and replace changes every match, or the first in one text`() {
        val texts = mapOf("a" to "Hello hello", "b" to "Bye")
        assertEquals(mapOf("a" to "Hi Hi"), StoryFind.replaceAll(texts, "hello", "Hi", ignoreCase = true))
        assertEquals(mapOf("a" to "Hello Hi"), StoryFind.replaceAll(texts, "hello", "Hi", ignoreCase = false))
        assertEquals("Hi hello", StoryFind.replaceFirst("Hello hello", "hello", "Hi", ignoreCase = true))
        assertEquals(listOf("a"), StoryFind.matches(texts.toList(), "HELLO", ignoreCase = true))
    }

    @Test fun `apply tool settings restyles only the ticked texts`() {
        val document = book.copy(comic = null)
        val upserts = StoryText.upserts(document, StoryEdits(styled = setOf("t-a"))) { it.copy(textSize = 99f) }
        assertEquals(listOf("t-a"), upserts.map { it.second.id })
        assertEquals(99f, upserts.single().second.textSize)
    }

    @Test fun `a PDF opens with the chosen page layout, right to left for a right-bound book`() {
        val bytes = java.io.ByteArrayOutputStream().also { out ->
            PrintPdfWriter(out).apply {
                page(10, 10, 2, 2, emptyList()) { _, row -> row.fill(0xFFFFFFFF.toInt()) }
                finish(PdfPageLayout.TWO_UP, rightToLeft = true)
            }
        }.toString(Charsets.ISO_8859_1)
        assertTrue(bytes.contains("/PageLayout /TwoPageRight"))
        assertTrue(bytes.contains("/Direction /R2L"))
    }
}
