package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawingColorHistoryTest {
    @Test fun historyKeepsSixtyFourNewestFirstWithoutRepeats() {
        assertEquals(64, DrawingColorHistory.LIMIT)
        val history = (0 until 100).fold(emptyList<Int>()) { list, index -> DrawingColorHistory.record(list, 0xff000000.toInt() or index) }
        assertEquals(DrawingColorHistory.LIMIT, history.size)
        assertEquals(0xff000000.toInt() or 99, history.first())
        assertEquals(0xff000000.toInt() or 36, history.last())
        val again = DrawingColorHistory.record(history, 0xff000000.toInt() or 50)
        assertEquals(0xff000000.toInt() or 50, again.first())
        assertEquals("a repeat moves to the front", DrawingColorHistory.LIMIT, again.size)
    }

    @Test fun theCodecKeepsPalettesAtThirtyTwoButHistoryLonger() {
        val colours = (0 until 70).map { 0xff000000.toInt() or it }
        assertEquals(32, ColorPaletteCodec.decode(ColorPaletteCodec.encode(colours)).size)
        val encoded = ColorPaletteCodec.encode(colours, DrawingColorHistory.LIMIT)
        assertEquals(colours.take(64), ColorPaletteCodec.decode(encoded, DrawingColorHistory.LIMIT))
    }
}
