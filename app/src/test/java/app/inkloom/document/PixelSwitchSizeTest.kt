package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PixelSwitchSizeTest {
    @Test fun aPageTooLargeOrFractionalForAPixelFileGetsAWholeSizeInRange() {
        assertEquals(724 to 1024, DocumentKinds.pixelSize(InkPage(width = 2480f, height = 3508f)))
        assertEquals(513 to 300, DocumentKinds.pixelSize(InkPage(width = 512.6f, height = 300f)))
        assertNull(DocumentKinds.pixelSize(InkPage(width = 640f, height = 480f)))
        val doc = InkDocument(title = "A", pages = listOf(InkPage(width = 640f, height = 480f), InkPage(id = "big", width = 2048f, height = 2048f)))
        assertEquals(mapOf("big" to (1024 to 1024)), DocumentKinds.pixelResizes(doc))
    }
}
