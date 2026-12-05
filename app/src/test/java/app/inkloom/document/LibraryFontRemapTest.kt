package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

/** A library restored on another device keeps every imported font a text uses. */
class LibraryFontRemapTest {
    @Test fun perCharacterAndRubyFontsFollowTheRestoredFont() {
        val old = TextFonts.IMPORTED + "A"; val new = TextFonts.IMPORTED + "B"
        val text = PageElement.Text(x = 0f, y = 0f, text = "abc", fontFamily = old,
            styles = listOf(TextStyleSpan(0, 1, fontFamily = old), TextStyleSpan(1, 2, fontFamily = "system:serif")),
            look = TextLook(ruby = RubyLook(font = old)))
        val restored = LibraryFileBackup.remapFonts(listOf(text), mapOf("A" to "B")).single() as PageElement.Text
        assertEquals(new, restored.fontFamily)
        assertEquals(listOf(new, "system:serif"), restored.styles.map { it.fontFamily })
        assertEquals(new, restored.look.ruby.font)
    }
}
