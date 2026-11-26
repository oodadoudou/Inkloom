package app.inkloom.pixel

import app.inkloom.document.PageTileset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TilesetsTest {
    private val r = 0xFFFF0000.toInt()
    private val b = 0xFF0000FF.toInt()
    // 6 × 2 of 2 × 2 tiles: A, A flipped left-right, empty.
    private val layer = intArrayOf(r, b, b, r, 0, 0,
                                   r, r, r, r, 0, 0)

    @Test fun syncAddsEachNewTileOnceFlipsIncluded() {
        val set = Tilesets.sync(PageTileset(2), layer, 6, 2)
        assertEquals(1, set.tiles.size)
        assertArrayEquals(intArrayOf(r, b, r, r), Tilesets.tiles(set)[0])
        assertEquals("syncing again adds nothing", set, Tilesets.sync(set, layer, 6, 2))
    }

    @Test fun usageCellsAndCleanUp() {
        val extra = TileCodec.encode(intArrayOf(b, b, b, b))
        val set = Tilesets.sync(PageTileset(2), layer, 6, 2).let { it.copy(tiles = it.tiles + extra) }
        assertArrayEquals(intArrayOf(2, 0), Tilesets.usage(set, layer, 6, 2))
        assertEquals(listOf(0 to 0, 1 to 0), Tilesets.cellsOf(set, 0, layer, 6, 2))
        assertEquals(1, Tilesets.cleanUp(set, layer, 6, 2).tiles.size)
        assertEquals(1, Tilesets.remove(set, 0).tiles.size)
    }

    @Test fun variantsFlipEachWay() {
        val tile = intArrayOf(1, 2, 3, 4)
        assertArrayEquals(intArrayOf(2, 1, 4, 3), Tilesets.variant(tile, 2, flipX = true, flipY = false))
        assertArrayEquals(intArrayOf(3, 4, 1, 2), Tilesets.variant(tile, 2, flipX = false, flipY = true))
    }
}
