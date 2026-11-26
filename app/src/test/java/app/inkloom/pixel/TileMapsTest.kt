package app.inkloom.pixel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileMapsTest {
    private val r = 0xFFFF0000.toInt()
    private val b = 0xFF0000FF.toInt()

    @Test fun identicalAndFlippedTilesAreStoredOnce() {
        // A 6 × 2 picture of 2 × 2 tiles: a tile, the same tile flipped left-right, and an empty cell.
        val pixels = intArrayOf(
            r, b, b, r, 0, 0,
            r, r, r, r, 0, 0)
        val map = TileMaps.build(listOf("Ground" to pixels), 6, 2, 2)
        assertEquals(1, map.tileset.tiles.size)
        val cells = map.layers.single().cells
        assertEquals(1, cells[0])
        assertEquals("the flipped copy points at tile 1 with the flip flag", 1 or TileMaps.FLIP_H, cells[1])
        assertEquals("empty", 0, cells[2])
    }

    @Test fun layersShareOneTilesetAndTheMapIsTiledJson() {
        val a = intArrayOf(r, r, r, r)
        val map = TileMaps.build(listOf("A" to a, "B" to a.copyOf()), 2, 2, 2)
        assertEquals(1, map.tileset.tiles.size)
        assertArrayEquals(intArrayOf(1), map.layers[1].cells)
        val (image, w, h) = TileMaps.tilesetImage(map.tileset)
        assertEquals(2, w); assertEquals(2, h); assertArrayEquals(a, image)
        val json = TileMaps.tmj(map, "tiles.png", w, h)
        assertTrue(json, json.contains("\"type\":\"tilelayer\"") && json.contains("\"firstgid\":1") && json.contains("\"data\":[1]"))
    }

    @Test fun flagsAreWrittenAsUnsignedNumbers() {
        val pixels = intArrayOf(r, b, b, r, b, r, r, b)
        val map = TileMaps.build(listOf("L" to pixels), 4, 2, 2)
        val json = TileMaps.tmj(map, "t.png", 2, 2)
        assertTrue(json, json.contains((0x80000001L).toString()))
    }
}
