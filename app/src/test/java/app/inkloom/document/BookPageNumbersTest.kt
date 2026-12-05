package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookPageNumbersTest {
    @Test fun aComicsPagesAreNumberedAndFoundWithoutItsCovers() {
        val setup = ComicSetup(100f, 200f, 5f, ComicMargins(10f, 20f, 15f, 5f), cover = ComicCover(CoverLayout.SEPARATE))
        fun page(id: String) = InkPage(id = id, width = 110f, height = 210f, dpi = 25.4f)
        val book = InkDocument(title = "Book", comic = setup, pages = listOf(page("front").copy(cover = CoverPage.FRONT),
            page("one"), page("two").copy(customNumber = "ii"), page("three"), page("back").copy(cover = CoverPage.BACK)))
        assertEquals(listOf(null, "1", "ii", "3", null), book.pages.indices.map { BookPageNumbers.label(book, it) })
        assertEquals(3, BookPageNumbers.count(book))
        assertEquals(2, BookPageNumbers.find(book, "ii"))
        assertEquals(3, BookPageNumbers.find(book, "3"))
        assertNull(BookPageNumbers.find(book, "4"))
    }
}
