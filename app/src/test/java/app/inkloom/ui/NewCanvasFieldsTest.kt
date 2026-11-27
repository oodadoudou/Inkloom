package app.inkloom.ui

import app.inkloom.document.DocumentKind
import app.inkloom.document.DocumentKinds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's New dialog: size in px and resolution in dpi. */
class NewCanvasFieldsTest {
    @Test
    fun aNewCanvasTakesTheTypedResolution() {
        assertNull(pictureDpi(DocumentKind.CANVAS, ""))
        assertEquals(350, pictureDpi(DocumentKind.CANVAS, " 350 "))
        assertNull("Pixel files keep 72 dpi", pictureDpi(DocumentKind.PIXEL, "300"))
        assertTrue(validPictureDpi(DocumentKind.CANVAS, ""))
        assertFalse(validPictureDpi(DocumentKind.CANVAS, "20"))
        assertEquals(350f, DocumentKinds.picture("A", DocumentKind.CANVAS, 2480, 3508, 0xFFFFFFFF, 350).pages.single().dpi)
        assertEquals(300f, DocumentKinds.picture("A", DocumentKind.CANVAS, 2480, 3508, 0xFFFFFFFF).pages.single().dpi)
    }
}
