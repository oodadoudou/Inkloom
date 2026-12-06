package app.inkloom.document.clip

import app.inkloom.document.PageElement
import app.inkloom.document.TextJustify
import app.inkloom.document.TextLook
import app.inkloom.document.TextStyleSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Parts of a text in their own size or colour stay so in a .clip text layer, across a line break. */
class ClipStyledTextTest {
    @Test fun ownSizeAndColourSurviveTheClipTextLayer() {
        val styles = listOf(TextStyleSpan(1, 3, colorArgb = 0xFFCC2020), TextStyleSpan(6, 8, size = 60f))
        val written = PageElement.Text(x = .1f, y = .1f, width = 400f, height = 200f, layerId = "l",
            text = "Abcd\nefgh", textSize = 40f, styles = styles)
        val dpi = 72f
        val attributes = ClipText.encode(written, 100, 100, 400, 200, written.textSize)
        val read = ClipText.read(ClipText.string(written), attributes, false, 0, 0, 1000, 1000, dpi, "l")
        val text = (read as? ClipText.Read.Text ?: error(read.toString())).text
        assertEquals(written.text, text.text)
        assertEquals(styles, text.styles)
    }

    @Test fun aPartInAnotherFontStaysPixels() {
        val text = PageElement.Text(x = 0f, y = 0f, width = 100f, height = 50f, layerId = "l", text = "Abc",
            styles = listOf(TextStyleSpan(0, 1, fontFamily = "Serif")))
        assertFalse(ClipText.writable(text))
    }

    /** A .clip text layer would lay these out without the setting, so they go into the layer's pixels. */
    @Test fun kerningJustifyAndSkewStayPixels() {
        val text = PageElement.Text(x = 0f, y = 0f, width = 100f, height = 50f, layerId = "l", text = "Abc")
        assertFalse(ClipText.writable(text.copy(styles = listOf(TextStyleSpan(0, 1, kern = .2f)))))
        assertFalse(ClipText.writable(text.copy(look = TextLook(justify = TextJustify.values().last()))))
        assertFalse(ClipText.writable(text.copy(skewDegrees = 10f)))
    }
}
