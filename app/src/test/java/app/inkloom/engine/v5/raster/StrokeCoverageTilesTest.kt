package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.surface.PixelTileKey
import org.junit.Assert.assertEquals
import org.junit.Test

class StrokeCoverageTilesTest {
    private val key = PixelTileKey(0, 0)

    @Test fun `a checkpoint brings back what the stroke had laid`() {
        val tiles = StrokeCoverageTiles(4)
        tiles.openCheckpoint(1L)
        tiles.edit(key)[0] = 10
        tiles.openCheckpoint(2L)
        tiles.edit(key)[0] = 20
        tiles.rollbackToCheckpoint(2L)
        assertEquals(10, tiles.edit(key)[0].toInt())
        tiles.edit(key)[0] = 30
        tiles.rollbackToCheckpoint(2L)
        assertEquals("a checkpoint stays open", 10, tiles.edit(key)[0].toInt())
        tiles.rollbackToCheckpoint(1L)
        assertEquals(0, tiles.byteSize)
    }

    @Test fun `sixteen bits hold small steps of paint`() {
        assertEquals(1f, StrokeCoverageTiles.value(StrokeCoverageTiles.stored(1f)), 0f)
        assertEquals(.001f, StrokeCoverageTiles.value(StrokeCoverageTiles.stored(.001f)), .00001f)
    }
}
