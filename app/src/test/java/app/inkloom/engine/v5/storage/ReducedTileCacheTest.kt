package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.PackedRgbaF16
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.random.Random

/** Small pictures of a layer come from smaller copies of its tiles, made once for each tile's pixels. */
class ReducedTileCacheTest {
    @get:Rule val temporary = TemporaryFolder()

    // Neither side is a whole number of tiles, nor of the pixels made into one.
    private val width = 299
    private val height = 203
    private val whole = PixelRect(0, 0, width, height)

    private fun store() = PixelTileArchiveStore(temporary.newFolder(), DecodedTileCache(), pageable = true)

    private fun PixelTileSurface.paint(area: PixelRect, seed: Int) = beginWrite("paint").run {
        val random = Random(seed)
        for (y in area.top until area.bottom) for (x in area.left until area.right) {
            val a = random.nextInt(256)
            setPixel(x, y, (a shl 24) or (random.nextInt(a + 1) shl 16) or (random.nextInt(a + 1) shl 8) or random.nextInt(a + 1))
        }
        commit().close()
    }

    private fun mean(source: PixelTileSurfaceSnapshot, factor: Int, x: Int, y: Int): Int {
        val pixels = (y * factor until minOf(height, (y + 1) * factor)).flatMap { sy -> (x * factor until minOf(width, (x + 1) * factor)).map { sx -> source.pixelAt(sx, sy) } }
        return listOf(24, 16, 8, 0).fold(0) { packed, shift -> packed or ((pixels.sumOf { it ushr shift and 255 } + pixels.size / 2) / pixels.size shl shift) }
    }

    @Test fun everyPixelIsTheMeanOfThePixelsItStandsFor() {
        val store = store()
        val surface = PixelTileSurface(width, height, tileSize = 64).apply { paint(PixelRect(0, 0, 299, 130), 1); paint(PixelRect(200, 190, 299, 203), 2) }
        val saved = store.save(surface.snapshot())
        for (factor in listOf(2, 8, 32)) {
            val small = store.loadReduced(saved, factor, whole, ReducedTileCache(1L shl 20)).snapshot()
            assertEquals((width + factor - 1) / factor, small.logicalWidth)
            assertEquals((height + factor - 1) / factor, small.logicalHeight)
            for (y in 0 until small.logicalHeight) for (x in 0 until small.logicalWidth)
                assertEquals("$factor times smaller at $x, $y", mean(surface.snapshot(), factor, x, y), small.pixelAt(x, y))
        }
    }

    @Test fun afterAStrokeOnlyItsTilesAreReadAndAnUndoReadsNone() {
        val store = store()
        val reduced = ReducedTileCache(1L shl 20)
        val surface = PixelTileSurface(width, height, tileSize = 64).apply { paint(whole, 3) }
        val before = store.save(surface.snapshot())
        val first = store.loadReduced(before, 8, whole, reduced).snapshot()
        assertEquals(surface.snapshot().tileCount, reduced.tilesRead)
        surface.paint(PixelRect(60, 10, 70, 20), 4)
        val after = store.save(surface.snapshot(), before)
        val second = store.loadReduced(after, 8, whole, reduced).snapshot()
        assertEquals(surface.snapshot().tileCount + 2, reduced.tilesRead)
        for (y in 0 until second.logicalHeight) for (x in 0 until second.logicalWidth) assertEquals(mean(surface.snapshot(), 8, x, y), second.pixelAt(x, y))
        val undone = store.loadReduced(before, 8, whole, reduced).snapshot()
        assertEquals(surface.snapshot().tileCount + 2, reduced.tilesRead)
        for (y in 0 until undone.logicalHeight) for (x in 0 until undone.logicalWidth) assertEquals(first.pixelAt(x, y), undone.pixelAt(x, y))
    }

    @Test fun onlyTheTilesInTheShownPartAreReadAndAFlatFillIsReadOnce() {
        val store = store()
        val surface = PixelTileSurface(512, 512, tileSize = 64).apply {
            beginWrite("fill").run { for (y in 0 until 512) for (x in 0 until 512) setPixel(x, y, 0xff336699.toInt()); commit().close() }
        }
        val saved = store.save(surface.snapshot())
        val reduced = ReducedTileCache(1L shl 20)
        val part = store.loadReduced(saved, 4, PixelRect(64, 64, 128, 128), reduced).snapshot()
        assertEquals(1, reduced.tilesRead)
        assertEquals(0xff336699.toInt(), part.pixelAt(16, 16))
        assertEquals(0, part.pixelAt(15, 16)); assertEquals(0, part.pixelAt(32, 16))
        val all = store.loadReduced(saved, 4, PixelRect(0, 0, 512, 512), reduced).snapshot()
        assertEquals(1, reduced.tilesRead)
        for (y in 0 until 128) for (x in 0 until 128) assertEquals(0xff336699.toInt(), all.pixelAt(x, y))
    }

    @Test fun highPrecisionTilesKeepTheirColours() {
        val store = store()
        val format = PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
        val surface = PixelTileSurface(width, height, tileSize = 64, pixelFormat = format).apply { paint(whole, 5) }
        val small = store.loadReduced(store.save(surface.snapshot()), 8, whole, ReducedTileCache(1L shl 20)).snapshot()
        assertEquals(format, small.pixelFormat)
        for ((x, y) in listOf(0 to 0, 9 to 3, 37 to 25)) {
            val pixels = (y * 8 until minOf(height, y * 8 + 8)).flatMap { sy -> (x * 8 until minOf(width, x * 8 + 8)).map { sx -> surface.snapshot().packedF16At(sx, sy) } }
            val at = small.packedF16At(x, y)
            assertEquals(pixels.map(PackedRgbaF16::premultipliedGreen).average().toFloat(), PackedRgbaF16.premultipliedGreen(at), .002f)
            assertEquals(pixels.map(PackedRgbaF16::alpha).average().toFloat(), PackedRgbaF16.alpha(at), .002f)
        }
    }

    @Test fun theCacheStaysWithinItsRoom() {
        val store = store()
        val reduced = ReducedTileCache(6_000)
        val surface = PixelTileSurface(width, height, tileSize = 64).apply { paint(whole, 6) }
        val small = store.loadReduced(store.save(surface.snapshot()), 8, whole, reduced).snapshot()
        assertTrue(reduced.retainedByteSize <= 6_000)
        assertEquals(mean(surface.snapshot(), 8, 0, 0), small.pixelAt(0, 0))
    }

    @Test fun aTileIsMadeSmallerOnlyAsFarAsThePictureAllows() {
        assertEquals(16, ReducedTileCache.factorFor(512f / 8192, 512f / 8192, 128))
        assertEquals(1, ReducedTileCache.factorFor(.6f, .6f, 128))
        assertEquals(2, ReducedTileCache.factorFor(.5f, .3f, 128))
        assertEquals(32, ReducedTileCache.factorFor(.001f, .001f, 128))
    }
}
