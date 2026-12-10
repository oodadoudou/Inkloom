package app.inkloom.engine.v5.storage

import android.graphics.Bitmap
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A page-wide stroke is saved a band at a time, and the tiles it replaces are not read back first. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargePatchSaveTest {
    private fun opaque(x: Int, y: Int) = (0xff shl 24) or ((x * 7 and 0xff) shl 16) or ((y * 5 and 0xff) shl 8) or (x + y and 0xff)

    private fun painted(width: Int, height: Int) = PixelTileSurface(width, height, tileSize = 64).apply {
        beginWrite("fixture").run {
            for (y in 0 until height step 3) for (x in 0 until width step 5) setPixel(x, y, opaque(x, y))
            commit().close()
        }
    }

    @Test fun aTallRegionRendersTheSamePixelsInBands() {
        val surface = painted(200, 300)
        val region = PixelRect(3, 5, 197, 290)
        val bitmap = PixelTileBitmapAdapter.render(surface.snapshot(), region)
        assertEquals(region.width, bitmap.width)
        assertEquals(region.height, bitmap.height)
        for (y in region.top until region.bottom step 7) for (x in region.left until region.right step 11) {
            assertEquals(surface.snapshot().pixelAt(x, y), bitmap.getPixel(x - region.left, y - region.top))
        }
    }

    @Test fun aTallPatchIsWrittenBackExactlyInBands() {
        val source = painted(200, 300)
        val region = PixelRect(10, 20, 190, 290)
        val patch = PixelTileBitmapAdapter.render(source.snapshot(), region)
        val target = PixelTileSurface(200, 300, tileSize = 64).apply {
            beginWrite("old pixels").run { setPixel(50, 100, 0xff0000ff.toInt()); setPixel(5, 5, 0xff00ff00.toInt()); commit().close() }
        }
        PixelTileBitmapAdapter.replaceRotatedRegion(target, region, 0, patch)
        for (y in region.top until region.bottom step 3) for (x in region.left until region.right step 5) {
            assertEquals(source.snapshot().pixelAt(x, y), target.snapshot().pixelAt(x, y))
        }
        assertEquals(source.snapshot().pixelAt(50, 100), target.snapshot().pixelAt(50, 100))
        // Outside the patch the old pixels stay.
        assertEquals(0xff00ff00.toInt(), target.snapshot().pixelAt(5, 5))
    }

    @Test fun aSaveKeepsTheLiveTilesThePatchCoversAndCopiesTheRest() {
        val live = painted(200, 300)
        val region = PixelRect(0, 64, 200, 200)
        val coverage = RasterPatchCoverage(region, 64, 200, 300)
        val saved = PixelTileSurface(200, 300, tileSize = 64).apply {
            beginWrite("disk").run { setPixel(5, 5, 0xff00ff00.toInt()); setPixel(70, 100, 0xff0000ff.toInt()); commit().close() }
        }
        saved.adoptTiles(live.snapshot(), coverage::coversWhole)
        PixelTileBitmapAdapter.replaceRotatedRegion(saved, region, 0, PixelTileBitmapAdapter.render(live.snapshot(), region),
            skip = coverage::coversWhole)

        // A whole tile is the live one itself, not a copy.
        assertTrue(saved.publishedTile(PixelTileKey(1, 1)) === live.publishedTile(PixelTileKey(1, 1)))
        for (y in region.top until region.bottom step 3) for (x in region.left until region.right step 5) {
            assertEquals(live.snapshot().pixelAt(x, y), saved.snapshot().pixelAt(x, y))
        }
        assertEquals(0xff00ff00.toInt(), saved.snapshot().pixelAt(5, 5))
    }

    @Test fun coverageCountsOnlyTilesThePatchReplacesWhole() {
        val coverage = RasterPatchCoverage(PixelRect(0, 10, 200, 300), tileSize = 64, logicalWidth = 200, logicalHeight = 300)
        assertFalse(coverage.coversWhole(PixelTileKey(0, 0)))
        assertTrue(coverage.coversWhole(PixelTileKey(0, 1)))
        // Edge tiles count by their part inside the surface.
        assertTrue(coverage.coversWhole(PixelTileKey(3, 4)))
        assertFalse(RasterPatchCoverage(PixelRect(0, 0, 199, 300), 64, 200, 300).coversWhole(PixelTileKey(3, 2)))
    }

    @Test fun decodingCanLeaveCoveredTilesOut() {
        val source = painted(200, 300)
        val encoded = PixelTileArchiveCodec.encode(source.snapshot())
        val skipped = PixelTileKey(1, 1)
        val restored = PixelTileArchiveCodec.decode(encoded.manifest, { it == skipped }, encoded.blobs::get)
        assertNull(restored.publishedTile(skipped))
        assertEquals(source.snapshot().pixelAt(5, 3), restored.snapshot().pixelAt(5, 3))
        assertEquals(source.tileCount - 1, restored.tileCount)
    }
}
