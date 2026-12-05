package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TextCharacterStyleTest {
    @get:Rule val folder = TemporaryFolder()
    private val measure = object : TextMeasure {
        override fun width(text: String, size: Float) = text.length * size * .5f
        override fun middle(size: Float) = size * .38f
    }

    @Test fun selectedLettersTakeTheirOwnSizeAndColour() {
        val text = "abcdef"
        val styles = TextStyleSpans.apply(text, emptyList(), 2, 4) { it.copy(size = 40f, colorArgb = 0xFFFF0000) }
        assertEquals(listOf(TextStyleSpan(2, 4, 40f, 0xFFFF0000)), styles)
        val spec = TextLayoutSpec(listOf(text), size = 20f, boxWidth = 500f, boxHeight = 200f, styles = TextStyleSpans.lineStyles(text, TextListStyle.NONE, styles))
        val runs = TextLayoutEngine.layout(spec, measure).runs
        assertEquals(listOf("ab", "cd", "ef"), runs.map { it.text })
        assertEquals(40f, runs[1].size, 0f); assertEquals(0xFFFF0000, runs[1].colorArgb)
        assertEquals("the line is as tall as its largest letters", 40f, runs[0].y, .01f)
        assertEquals("runs follow on at their own widths", 20f + 40f, runs[2].x, .01f)
    }

    @Test fun verticalTextKeepsItsRubyWhenALetterHasItsOwnStyle() {
        val text = "漢字です"
        val styles = TextStyleSpans.apply(text, emptyList(), 2, 3) { it.copy(colorArgb = 0xFFFF0000) }
        val spec = TextLayoutSpec(listOf(text), listOf(LineRuby(0, 0, 2, "かんじ")), size = 20f, boxWidth = 200f, boxHeight = 500f, vertical = true,
            styles = TextStyleSpans.lineStyles(text, TextListStyle.NONE, styles))

        val ruby = TextLayoutEngine.layout(spec, measure).runs.filter { it.ruby }

        assertEquals(listOf("か", "ん", "じ"), ruby.map { it.text })
    }

    @Test fun wrappedTextBreaksWhereLargerLettersReachTheEdge() {
        val text = "aaaa bbbb"
        val styles = TextStyleSpans.apply(text, emptyList(), 5, 9) { it.copy(size = 40f) }
        val spec = TextLayoutSpec(listOf(text), size = 20f, boxWidth = 100f, boxHeight = 300f, wrap = true,
            styles = TextStyleSpans.lineStyles(text, TextListStyle.NONE, styles))

        val runs = TextLayoutEngine.layout(spec, measure).runs
        val large = runs.first { it.text == "bbbb" }

        assertEquals("the large word starts the next line", 0f, large.x, .01f)
        assertTrue(large.y > runs.first { it.text.startsWith("aaaa") }.y)
    }

    @Test fun typingInsideAStyledRunKeepsTheStyleAndEditsElsewhereShiftIt() {
        val spans = listOf(TextStyleSpan(2, 4, colorArgb = 0xFF00FF00))
        assertEquals(listOf(TextStyleSpan(2, 5, colorArgb = 0xFF00FF00)), TextStyleSpans.reconcile("abcdef", "abcXdef", spans))
        assertEquals(listOf(TextStyleSpan(3, 5, colorArgb = 0xFF00FF00)), TextStyleSpans.reconcile("abcdef", "Zabcdef", spans))
        assertTrue(TextStyleSpans.reconcile("abcdef", "abef", spans).isEmpty())
    }

    @Test fun clearingAStyleMergesBackToPlainText() {
        val styled = TextStyleSpans.apply("abcdef", emptyList(), 0, 6) { it.copy(size = 30f) }
        val cleared = TextStyleSpans.apply("abcdef", styled, 0, 6) { it.copy(size = null) }
        assertTrue(cleared.isEmpty())
    }

    @Test fun oldTextOpensUnstyledAndLaysOutAsBefore() {
        val old = Json { ignoreUnknownKeys = true }.decodeFromString(PageElement.serializer(), """{"type":"text","x":0.1,"y":0.1,"text":"ab\ncd"}""") as PageElement.Text
        assertTrue(old.styles.isEmpty()); assertEquals(0f, old.skewDegrees, 0f)
        val spec = TextElementLayout.spec(old, 1f, 600f, 200f)
        assertTrue(spec.styles.isEmpty())
        val runs = TextLayoutEngine.layout(spec, measure).runs
        assertEquals(listOf(42f, 42f + 42f * 1.2f), runs.map { it.y })
    }

    @Test fun favouriteFontsStayAcrossSessions() {
        val favorites = FontFavorites(folder.root)
        favorites.toggle("system:serif"); favorites.toggle(null)
        assertEquals(listOf("system:serif", FontFavorites.DEFAULT), FontFavorites(folder.root).list())
        favorites.toggle("system:serif")
        assertEquals(listOf(FontFavorites.DEFAULT), FontFavorites(folder.root).list())
    }
}
