package app.inkloom.engine.v5.raster

import org.junit.Assert.assertEquals
import org.junit.Test

class PageTextureTilesTest {
    @Test fun `each page pixel is read once while its tile is kept, and again after it was dropped`() {
        var reads = 0
        val texture = PageTextureTiles(4) { x, y -> reads++; x + y * 100f }
        fun at(x: Int, y: Int) = texture.tile(x / 4, y / 4).at(x, y)
        repeat(3) { assertEquals(205f, at(5, 2), 0f); assertEquals(903f, at(3, 9), 0f) }
        assertEquals(2, reads)
        for (column in 10 until 10 + PageTextureTiles.MAXIMUM_TILES) assertEquals(column * 4f, at(column * 4, 0), 0f)
        assertEquals(205f, at(5, 2), 0f)
        assertEquals(3 + PageTextureTiles.MAXIMUM_TILES, reads)
    }
}
