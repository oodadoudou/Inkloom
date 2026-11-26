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

    @Test fun linkedTilesRepeatAStrokeInEveryIdenticalTile() {
        // Three 2 × 2 tiles across: two identical, one different.
        val pixels = intArrayOf(r, 0, r, 0, b, 0,
                                0, 0, 0, 0, 0, 0)
        val links = TileMaps.Links(pixels, 6, 2, 2)
        assertEquals(listOf(3 to 1), links.instances(1, 1))
        assertEquals("a tile with no twin paints alone", emptyList<Pair<Int, Int>>(), links.instances(5, 1))
        val surface = app.inkloom.engine.v5.surface.PixelTileSurface(6, 2)
        val pencil = PixelPencil(b, 1, PixelShape.SQUARE, instances = links::instances)
        val paint = PixelPaintOp(surface, pencil).begin(app.inkloom.engine.v5.raster.PaintOpContext(1L, surface.revision, "t"))
        val session = app.inkloom.engine.v5.stroke.DirectStrokeSession(1L, 1f)
        fun sample(i: Long, phase: app.inkloom.engine.v5.input.InputPhase) = app.inkloom.engine.v5.input.InputSample(i, phase,
            app.inkloom.engine.v5.input.InputTool.STYLUS, app.inkloom.engine.v5.coordinates.DocumentPoint(1.5f, 1.5f), i, i, 1f, 0f, 0f)
        paint.apply(session.begin(sample(0, app.inkloom.engine.v5.input.InputPhase.DOWN)))
        paint.finish(session.finish(sample(1, app.inkloom.engine.v5.input.InputPhase.UP)))
        (paint as app.inkloom.engine.v5.raster.PublishablePaintOpSession).publish().record.close()
        assertEquals(b, surface.pixelAt(1, 1)); assertEquals("its twin too", b, surface.pixelAt(3, 1))
        assertEquals(0, surface.pixelAt(5, 1) ushr 24)
    }
}
