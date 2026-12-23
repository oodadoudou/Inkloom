package app.inkloom.engine.v5.android

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ReducedTileTest {
    @Test fun eachPixelIsTheMeanOfTheOnesItStandsFor() {
        val source = IntArray(16)
        source[0] = 0xFF804020.toInt(); source[1] = 0xFF804020.toInt()
        val reduced = PixelTileBitmapAdapter.reduced(source, stride = 4, width = 4, height = 4, level = 1)
        assertEquals(4, reduced.size)
        assertEquals(0x80402010.toInt(), reduced[0])
        assertEquals(0, reduced[1])
    }

    @Test fun whiteStaysWhiteAtEveryLevelAndAtTheEdge() {
        val source = IntArray(128 * 128) { if (it % 128 < 101 && it / 128 < 77) -1 else 0 }
        for (level in 1..3) {
            val reduced = PixelTileBitmapAdapter.reduced(source, stride = 128, width = 101, height = 77, level = level)
            assertArrayEquals(IntArray(reduced.size) { -1 }, reduced)
        }
    }
}
