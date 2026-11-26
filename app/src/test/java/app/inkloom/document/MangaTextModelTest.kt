package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaTextModelTest {
    private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }

    @Test fun oldTextObjectsDecodeWithTheNewFieldsOff() {
        val old = """{"type":"text","id":"t","x":0.1,"y":0.2,"width":300.0,"height":80.0,"text":"hello","textSize":30.0}"""
        val text = json.decodeFromString(PageElement.serializer(), old) as PageElement.Text
        assertEquals("hello", text.text)
        assertFalse(text.wrap); assertFalse(text.autoFit); assertFalse(text.vertical); assertFalse(text.centered)
        assertEquals(0f, text.edgeWidth); assertTrue(text.ruby.isEmpty())
        assertFalse(json.encodeToString(PageElement.serializer(), text).contains("ruby"))
    }

    @Test fun mangaTextAndBalloonsSurviveSerialization() {
        val text = PageElement.Text(id = "t", x = .1f, y = .1f, text = "漢字", wrap = true, vertical = true, edgeWidth = 3f,
            edgeArgb = 0xFF00FF00, ruby = listOf(RubySpan(0, 2, "かんじ")), centered = true)
        val balloon = PageElement.Balloon(id = "b", x = .2f, y = .3f, shape = BalloonShape.FLASH, lineWidth = 6f,
            tails = listOf(BalloonTail(.1f, 1.4f, curved = true, bend = -.2f)), textId = "t")
        listOf(text, balloon).forEach { element ->
            assertEquals(element, json.decodeFromString(PageElement.serializer(), json.encodeToString(PageElement.serializer(), element)))
        }
        assertTrue(json.encodeToString(PageElement.serializer(), balloon).contains("\"type\":\"balloon\""))
    }

    @Test fun rubyFollowsEditsAroundItAndDropsWhenItsBaseChanges() {
        val spans = listOf(RubySpan(2, 4, "かんじ"))
        assertEquals(listOf(RubySpan(4, 6, "かんじ")), RubySpans.reconcile("ab漢字c", "xyab漢字c", spans))
        assertEquals(spans, RubySpans.reconcile("ab漢字c", "ab漢字cdef", spans))
        assertTrue(RubySpans.reconcile("ab漢字c", "ab漢x字c", spans).isEmpty())
    }

    @Test fun rubyIsAddedOverTheFirstFreeOccurrence() {
        val first = RubySpans.add("字と字", emptyList(), "字", "じ")!!
        assertEquals(listOf(RubySpan(0, 1, "じ")), first)
        assertEquals(RubySpan(2, 3, "じ"), RubySpans.add("字と字", first, "字", "じ")!!.last())
        assertNull(RubySpans.add("字と字", first, "漢", "かん"))
    }

    @Test fun rubyMovesPastListMarkers() {
        val ruby = TextElementLayout.lineRuby("a\n漢字", TextListStyle.BULLET, listOf(RubySpan(2, 4, "かんじ")))
        assertEquals(listOf(LineRuby(1, 2, 4, "かんじ")), ruby)
        assertTrue(TextElementLayout.lineRuby("ab\ncd", TextListStyle.NONE, listOf(RubySpan(1, 4, "x"))).isEmpty())
    }

    @Test fun autoFitGrowsTheBoxToItsLines() {
        val text = PageElement.Text(x = .5f, y = .1f, width = 20f, height = 10f, text = "abcdefgh", textSize = 10f, wrap = true, autoFit = true, lineSpacing = 1f)
        val fitted = TextElementLayout.fitted(text, 100f, FixedMeasure)
        assertEquals(10f + 10f + 2.5f, fitted.height, .001f)
        val vertical = text.copy(text = "あいうえ", vertical = true, width = 10f, height = 20f)
        val fittedVertical = TextElementLayout.fitted(vertical, 100f, FixedMeasure)
        assertEquals(10f + 10f + 2.5f, fittedVertical.width, .001f)
        assertEquals(vertical.x * 100f + vertical.width, fittedVertical.x * 100f + fittedVertical.width, .001f)
        assertEquals(text, TextElementLayout.fitted(text.copy(autoFit = false), 100f, FixedMeasure).copy(autoFit = true))
    }
}
