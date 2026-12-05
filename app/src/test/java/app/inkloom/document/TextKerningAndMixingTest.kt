package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextKerningAndMixingTest {
    private val measure = object : TextMeasure {
        override fun width(text: String, size: Float) = text.length * size * .5f
        override fun middle(size: Float) = size * .38f
    }

    @Test fun manualKerningAtTheCaretMovesOnlyTheLettersAfterIt() {
        val text = "abcd"
        val styles = TextStyleSpans.apply(text, emptyList(), 1, 2) { it.copy(kern = .5f) }
        val spec = TextLayoutSpec(listOf(text), size = 20f, boxWidth = 500f, boxHeight = 200f, styles = TextStyleSpans.lineStyles(text, TextListStyle.NONE, styles))
        val x = TextLayoutEngine.layout(spec, measure).runs.associate { it.text to it.x }
        assertEquals(10f, x.getValue("b"), .01f)
        assertEquals("the letters after b move by half an em", 20f + 10f, x.getValue("cd"), .01f)
    }

    @Test fun justifiedStyledLinesReachTheFrameEdge() {
        val text = "aaaa bbbb"
        val styles = TextStyleSpans.apply(text, emptyList(), 0, 1) { it.copy(colorArgb = 0xFFFF0000) }
        val spec = TextLayoutSpec(listOf(text), size = 10f, boxWidth = 30f, boxHeight = 200f, wrap = true, justify = TextJustify.LAST_START,
            styles = TextStyleSpans.lineStyles(text, TextListStyle.NONE, styles))
        val first = TextLayoutEngine.layout(spec, measure).runs.filter { it.lineIndex == 0 }
        val right = first.maxOf { it.x + measure.width(it.text, it.size) }
        assertEquals(30f, right, .01f)
    }

    @Test fun aMixingFontSetsEachCharacterTypeInItsFontAndSize() {
        val mixing = MixingFont("M", "system:serif", MixingCharacterType.entries.map {
            if (it == MixingCharacterType.KANJI) MixingFontPart(it, enabled = true, font = "system:mincho", sizePercent = 120f) else MixingFontPart(it)
        })
        val typed = MixingFonts.applied(PageElement.Text(x = 0f, y = 0f, text = "あ漢a", textSize = 50f), 0, mixing)
        assertEquals("system:serif", typed.fontFamily)
        assertEquals(listOf(TextStyleSpan(1, 2, size = 60f, fontFamily = "system:mincho")), typed.styles)
    }

    @Test fun aMixingFontLeavesEarlierTextAlone() {
        val mixing = MixingFont("M", "system:serif")
        val joined = MixingFonts.applied(PageElement.Text(x = 0f, y = 0f, text = "old\nnew", fontFamily = "system:sans"), 4, mixing)
        assertEquals("system:sans", joined.fontFamily)
        assertEquals(listOf(TextStyleSpan(4, 7, fontFamily = "system:serif")), joined.styles)
        assertNull(MixingCharacterType.of(' '.code))
    }
}
