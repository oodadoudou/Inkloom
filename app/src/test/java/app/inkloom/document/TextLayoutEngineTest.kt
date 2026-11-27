package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ASCII is half an em wide, everything else a full em; the ideograph middle is 0.4 em. */
internal object FixedMeasure : TextMeasure {
    override fun width(text: String, size: Float): Float =
        text.codePoints().toArray().sumOf { (if (it < 0x80) .5 else 1.0) * size }.toFloat()
    override fun middle(size: Float): Float = size * .4f
}

class TextLayoutEngineTest {
    private fun layout(vararg lines: String, width: Float = 100f, height: Float = 100f, wrap: Boolean = false,
                       vertical: Boolean = false, ruby: List<LineRuby> = emptyList(), clip: Boolean = true,
                       alignment: InkTextAlignment = InkTextAlignment.START, lineSpacing: Float = 1.2f) =
        TextLayoutEngine.layout(TextLayoutSpec(lines.toList(), ruby, size = 10f, lineSpacing = lineSpacing, boxWidth = width,
            boxHeight = height, alignment = alignment, wrap = wrap, vertical = vertical, clip = clip), FixedMeasure)

    private fun TextLayout.texts() = runs.filterNot(PlacedRun::ruby).map(PlacedRun::text)

    @Test fun wrapsLatinWordsAtSpaces() {
        val result = layout("the quick brown fox", width = 60f, wrap = true)
        assertEquals(listOf("the quick", "brown fox"), result.texts())
        assertEquals(listOf(10f, 22f), result.runs.map(PlacedRun::y))
    }

    @Test fun breaksAWordLongerThanTheLineBetweenLetters() {
        assertEquals(listOf("abcd", "efgh", "ij"), layout("abcdefghij", width = 20f, wrap = true).texts())
    }

    @Test fun kinsokuKeepsClosingPunctuationOffTheLineStart() {
        val lines = layout("あいう。", width = 30f, wrap = true).texts()
        assertEquals(listOf("あい", "う。"), lines)
        assertTrue(lines.none { it.startsWith("。") })
        assertEquals(listOf("あ", "「い"), layout("あ「い", width = 20f, wrap = true).texts())
    }

    @Test fun unwrappedTextKeepsTheOldBaselinesAndLineLimit() {
        val result = layout("ab", "cdef", "gh", height = 30f, alignment = InkTextAlignment.CENTER)
        assertEquals(listOf("ab", "cdef"), result.texts())
        assertEquals(listOf(10f, 22f), result.runs.map(PlacedRun::y))
        assertEquals(listOf(45f, 40f), result.runs.map(PlacedRun::x))
        assertEquals(3, layout("ab", "cdef", "gh", height = 30f, clip = false).lineCount)
    }

    @Test fun extentGrowsWithEveryLine() {
        val one = layout("ab", clip = false).extent
        val three = layout("ab", "cd", "ef", clip = false).extent
        assertEquals(24f, three - one, .001f)
    }

    @Test fun verticalColumnsRunTopToBottomFromTheRight() {
        val runs = layout("あい", "う", vertical = true, lineSpacing = 1f).runs
        assertEquals(listOf("あ", "い", "う"), runs.map(PlacedRun::text))
        assertEquals(listOf(90f, 90f, 80f), runs.map(PlacedRun::x))
        assertEquals(listOf(9f, 19f, 9f), runs.map(PlacedRun::y))
        assertTrue(runs.none(PlacedRun::sideways))
    }

    @Test fun verticalPunctuationMovesOrTurnsAsInCsp() {
        val runs = layout("あ。「abc」12", vertical = true, lineSpacing = 1f).runs
        val stop = runs.single { it.text == "。" }
        assertEquals(95f, stop.x, .001f); assertEquals(14f, stop.y, .001f)
        val bracket = runs.single { it.text == "「" }
        assertTrue(bracket.sideways); assertEquals(91f, bracket.x, .001f); assertEquals(20f, bracket.y, .001f)
        val latin = runs.single { it.text == "abc" }  // three letters: past Auto TateChuYoko's two
        assertTrue(latin.sideways); assertEquals(30f, latin.y, .001f)
        val number = runs.single { it.text == "12" }
        assertFalse(number.sideways)
        assertEquals(9.5f, number.size, .001f)
        assertEquals(90.25f, number.x, .001f); assertEquals(63.8f, number.y, .001f)
    }

    @Test fun verticalTextWrapsAtTheBoxBottom() {
        val runs = layout("あいうえ", height = 20f, wrap = true, vertical = true, lineSpacing = 1f).runs
        assertEquals(listOf(90f, 90f, 80f, 80f), runs.map(PlacedRun::x))
        assertEquals(listOf(9f, 19f, 9f, 19f), runs.map(PlacedRun::y))
    }

    @Test fun rubySitsCentredOverItsBase() {
        val result = layout("漢字です", ruby = listOf(LineRuby(0, 0, 2, "かんじ")))
        val base = result.runs.single { !it.ruby }
        val ruby = result.runs.single(PlacedRun::ruby)
        assertEquals(15f, base.y, .001f)
        assertEquals(5f, ruby.size, .001f)
        assertEquals(2.5f, ruby.x, .001f)
        assertEquals(5.5f, ruby.y, .001f)
    }

    @Test fun aRubyBaseNeverSplitsAcrossLines() {
        val result = layout("ab漢字", width = 25f, wrap = true, ruby = listOf(LineRuby(0, 2, 4, "かんじ")))
        assertEquals(listOf("ab", "漢字"), result.texts())
        assertEquals(1, result.runs.single(PlacedRun::ruby).lineIndex)
    }

    @Test fun verticalRubyStandsBesideItsBase() {
        val runs = layout("漢字", vertical = true, lineSpacing = 1f, ruby = listOf(LineRuby(0, 0, 2, "かな"))).runs
        assertEquals(90f - 5f, runs.first { it.text == "漢" }.x, .001f)
        val ruby = runs.filter(PlacedRun::ruby)
        assertEquals(listOf("か", "な"), ruby.map(PlacedRun::text))
        assertEquals(listOf(95f, 95f), ruby.map(PlacedRun::x))
        assertEquals(listOf(9.5f, 14.5f), ruby.map(PlacedRun::y))
    }

    @Test fun centredTextSitsInTheMiddleOfTheBox() {
        val spec = TextLayoutSpec(listOf("ab"), size = 10f, lineSpacing = 1.2f, boxWidth = 100f, boxHeight = 100f, centered = true)
        val result = TextLayoutEngine.layout(spec, FixedMeasure)
        assertEquals((100f - result.extent) / 2f + 10f, result.runs.single().y, .001f)
    }
}
