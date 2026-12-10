package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerPaperTexture
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layer effects worked out a tile at a time give the whole-layer result, within a fixed memory budget. */
class LayerEffectTilesTest {
    private val width = 320
    private val height = 192
    private val tile = 64
    private val watercolor = PixelLayerEffects(border = LayerBorderEffect.Watercolor(rangePx = 12f, opacity = .75f, darkness = .5f, blurPx = 0f))

    /** Blobs that cross tile seams, so a rim near a seam needs the next tile's pixels. */
    private fun blobs() = PixelTileSurface(width, height, tileSize = tile).also { surface ->
        surface.beginWrite("blobs").run {
            for (y in 0 until height) for (x in 0 until width) {
                val inside = (x - 70) * (x - 70) + (y - 60) * (y - 60) < 50 * 50 || (x in 120 until 300 && y in 100 until 170)
                if (inside) setPixel(x, y, 0xFF2060C0.toInt())
            }
            commit().close()
        }
    }

    private fun wholeLayer(surface: PixelTileSurface, effects: PixelLayerEffects): IntArray =
        LayerEffectPixels.apply(surface.snapshot().copyPremultipliedPixels(app.inkloom.engine.v5.surface.PixelRect(0, 0, width, height)),
            width, height, 0, 0, effects)

    @Test fun eachTileMatchesTheWholeLayerAcrossTileSeams() {
        val surface = blobs()
        val input = PixelLayerProjectionInput("ink", surface.snapshot())
        for (effects in listOf(watercolor, watercolor.copy(paper = LayerPaperTexture(.6f, 150f)))) {
            val expected = wholeLayer(surface, effects)
            val tiles = LayerEffectTiles()
            for (key in surface.snapshot().tileKeys) {
                val pixels = tiles.rgba8(input, effects, key)
                for (y in 0 until tile) for (x in 0 until tile) {
                    val px = key.column * tile + x; val py = key.row * tile + y
                    if (px < width && py < height) assertEquals("($px, $py)", expected[py * width + px], pixels[y * tile + x])
                }
            }
        }
    }

    @Test fun theCompositorShowsTheSameAsTheWholeLayerWithoutACopyOfIt() {
        val surface = blobs()
        val expected = wholeLayer(surface, watercolor)
        val result = PixelGroupProjectionCache(width, height, tileSize = tile)
            .update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", surface.snapshot(), effects = watercolor)))).snapshot
        for (y in 0 until height) for (x in 0 until width) assertEquals("($x, $y)", expected[y * width + x], result.pixelAt(x, y))
    }

    @Test fun theCacheKeepsWithinItsBudgetAndRecomputesWhatItDropped() {
        val surface = blobs()
        val input = PixelLayerProjectionInput("ink", surface.snapshot())
        val tileBytes = tile * tile * 4L
        val tiles = LayerEffectTiles(budgetBytes = 3 * tileBytes)
        val keys = surface.snapshot().tileKeys.toList()
        assertTrue(keys.size > 3)
        val first = keys.associateWith { tiles.rgba8(input, watercolor, it).copyOf() }
        assertTrue("never more than the budget", tiles.heldBytes <= 3 * tileBytes)
        // The earliest tiles were dropped and come back the same.
        keys.forEach { assertTrue(first.getValue(it).contentEquals(tiles.rgba8(input, watercolor, it))) }
        assertTrue(tiles.heldBytes <= 3 * tileBytes)
    }

    @Test fun aChangeNearASeamRedoesTheNeighbourToo() {
        val surface = blobs()
        val tiles = LayerEffectTiles()
        val before = PixelLayerProjectionInput("ink", surface.snapshot())
        val right = PixelTileKey(2, 1)
        val old = tiles.rgba8(before, watercolor, right).copyOf()
        // Clear a column just left of the seam at x = 128: the rim inside the right tile moves.
        surface.beginWrite("cut").run { for (y in 100 until 170) for (x in 124 until 128) setPixel(x, y, 0); commit().close() }
        val after = PixelLayerProjectionInput("ink", surface.snapshot())
        val fresh = tiles.rgba8(after, watercolor, right)
        assertTrue(!old.contentEquals(fresh))
        assertTrue(fresh.contentEquals(LayerEffectTiles().rgba8(after, watercolor, right)))
    }
}
