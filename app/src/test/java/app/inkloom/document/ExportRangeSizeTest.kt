package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class ExportRangeSizeTest {
    @Test fun anExportRangeShrinksTheChosenSizeInsteadOfStretching() {
        val whole = InkPage(width = 2000f, height = 3000f)
        val trimmed = whole.copy(crop = PageCrop(.1f, .05f, .9f, .95f))
        val sized = ExportRanges.sized(PageRasterExportOptions(width = 1000, height = 1500), whole, trimmed)
        assertEquals(800, sized.width)
        assertEquals(1350, sized.height)
    }
}
