package app.inkloom.pixel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileCodecTest {
    @Test fun tilesRoundTripAndPixelArtStaysShort() {
        val tile = IntArray(256) { if (it % 16 < 4) 0xFFFF0000.toInt() else 0 }
        val text = TileCodec.encode(tile)
        assertArrayEquals(tile, TileCodec.decode(text))
        assertTrue("a two-colour 16 × 16 tile stays small: ${text.length}", text.length < 200)
        val noisy = IntArray(64) { it * 0x010203 or (0xFF shl 24) }
        assertArrayEquals(noisy, TileCodec.decode(TileCodec.encode(noisy)))
    }
}
