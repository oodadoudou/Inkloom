package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class FilesPrintTest {
    private val a4 = 595f to 842f

    @Test fun fitToPaperFillsTheNarrowSideAndCentres() {
        val box = PrintLayout.place(1000f, 500f, a4.first, a4.second, PrintSize.FIT)
        assertEquals(595f, box.width, .01f)
        assertEquals(297.5f, box.height, .01f)
        assertEquals(0f, box.left, .01f)
        assertEquals((842f - 297.5f) / 2f, box.top, .01f)
    }

    @Test fun actualSizeKeepsThePageSizeEvenPastThePaper() {
        val box = PrintLayout.place(700f, 900f, a4.first, a4.second, PrintSize.ACTUAL)
        assertEquals(700f, box.width, .01f)
        assertEquals(-52.5f, box.left, .01f)
    }

    @Test fun scaledPrintsAShareOfThePageWithinCspRange() {
        assertEquals(250f, PrintLayout.place(500f, 500f, a4.first, a4.second, PrintSize.SCALED, 50).width, .01f)
        assertEquals(50f, PrintLayout.place(500f, 500f, a4.first, a4.second, PrintSize.SCALED, 1).width, .01f)
    }

    @Test fun layeredAndInkloomFilesAreReadAsDocumentsNotPictures() {
        listOf("cover.clip", "page.PSD", "big.psb", "paint.ora", "scan.tif").forEach {
            assertEquals(it, FileObjectPictures.Kind.LAYERED, FileObjectPictures.kind(it))
        }
        assertEquals(FileObjectPictures.Kind.INKLOOM, FileObjectPictures.kind("book.inkloom"))
        assertEquals(FileObjectPictures.Kind.PICTURE, FileObjectPictures.kind("photo.png"))
    }
}
