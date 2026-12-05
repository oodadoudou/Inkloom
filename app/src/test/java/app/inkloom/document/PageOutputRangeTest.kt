package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class PageOutputRangeTest {
    @Test fun aCoversOnlyRangeKeptFromAnotherFilePrintsEveryPageOfAFileWithoutCovers() {
        val plain = InkDocument(title = "Notes", pages = listOf(InkPage(id = "a"), InkPage(id = "b")))
        assertEquals(listOf("a", "b"), PageOutput.pages(plain, PageOutputOptions(range = PageRange.COVERS)).map { it.id })
        val covered = plain.copy(pages = listOf(InkPage(id = "front", cover = CoverPage.FRONT)) + plain.pages)
        assertEquals(listOf("front"), PageOutput.pages(covered, PageOutputOptions(range = PageRange.COVERS)).map { it.id })
    }
}
