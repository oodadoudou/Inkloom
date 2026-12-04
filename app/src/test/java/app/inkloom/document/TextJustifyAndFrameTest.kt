package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextJustifyAndFrameTest {
    /** Every character is as wide as half the size. */
    private val measure = object : TextMeasure {
        override fun width(text: String, size: Float) = text.length * size / 2f
        override fun middle(size: Float) = size * .4f
    }

    private fun spec(text: String, justify: TextJustify = TextJustify.NONE, position: TextFramePosition = TextFramePosition.START) =
        TextLayoutSpec(lines = listOf(text), size = 20f, boxWidth = 100f, boxHeight = 200f, wrap = true, justify = justify, framePosition = position)

    @Test
    fun justifySpreadsWrappedLinesToBothEdgesAndLeavesTheLastLineAligned() {
        val layout = TextLayoutEngine.layout(spec("aaa bbbbbbb cc", TextJustify.LAST_END), measure)
        val first = layout.runs.filter { it.lineIndex == 0 }
        assertEquals(0f, first.first().x, .01f)
        // The first line's last letter ends at the right edge.
        assertEquals(100f, first.last().x + measure.width(first.last().text, 20f), .01f)
        val last = layout.runs.filter { it.lineIndex == layout.lineCount - 1 }
        assertEquals(100f, last.last().x + measure.width(last.last().text, 20f), .01f)
        assertTrue(last.size == 1)
    }

    @Test
    fun positionInFrameMovesTheLinesToTheBottomOfTheFrame() {
        val top = TextLayoutEngine.layout(spec("aa"), measure).runs.single().y
        val bottom = TextLayoutEngine.layout(spec("aa", position = TextFramePosition.END), measure).runs.single().y
        assertTrue("bottom $bottom top $top", bottom > 150f && top < 30f)
    }
}
