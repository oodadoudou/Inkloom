package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class SpreadExportRangeTest {
    @Test fun splittingASpreadKeepsTheExportRangeCrop() {
        val trimmed = InkPage(width = 2000f, height = 1400f, spread = true, crop = PageCrop(.25f, .125f, .75f, .875f))
        val (left, right) = PageSpreads.exportPages(InkDocument(title = "Book", pages = listOf(trimmed)), trimmed)
        assertEquals(PageCrop(.25f, .125f, .5f, .875f), left.crop)
        assertEquals(PageCrop(.5f, .125f, .75f, .875f), right.crop)
    }
}
