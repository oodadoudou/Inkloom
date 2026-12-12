package app.inkloom.document

import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.tools.RasterImageFilter
import app.inkloom.ui.FilterPreviewMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A filter is saved from its own tiles, not through a page-sized bitmap, and the layer it saves
 * is the one the old way saved, pixel for pixel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FilterWithoutPageCopyTest {
    private val width = 300
    private val height = 260
    private val assets by lazy { DocumentAssetService(RuntimeEnvironment.getApplication()) }

    /** Opaque ink on most of the layer, a band of half-covered ink, and an empty corner. */
    private fun layer() = PixelTileSurface(width, height, tileSize = 64).apply {
        beginWrite("fixture").run {
            for (y in 0 until height) for (x in 0 until width) {
                if (x > 250 && y > 200) continue
                val r = x * 7 and 0xff; val g = y * 5 and 0xff; val b = x + y and 0xff
                val alpha = if (y in 100 until 130) 0x80 else 0xff
                setPixel(x, y, (alpha shl 24) or ((r * alpha / 255) shl 16) or ((g * alpha / 255) shl 8) or (b * alpha / 255))
            }
            commit().close()
        }
    }

    private fun page(reference: RasterTileSurfaceRef, rotation: Int = 0, crop: PageCrop = PageCrop()): Pair<InkPage, InkLayer> {
        val ink = InkLayer(id = "ink", name = "Ink", rasterTileSurface = reference, rasterRotationQuarterTurns = rotation)
        return InkPage(width = width.toFloat(), height = height.toFloat(), layers = listOf(ink), crop = crop) to ink
    }

    /** The way a filter was saved before: the result drawn into a bitmap, then written over the layer. */
    private fun throughABitmap(page: InkPage, output: PixelTileSurfaceSnapshot): PixelTileSnapshotPixels {
        val bitmap = PixelTileBitmapAdapter.render(output)
        try {
            val surface = assets.composeVisibleRasterTilePatch(page, "ink", bitmap, 0, 0, output.logicalWidth, output.logicalHeight)
            return pixels(assets.loadRasterTileSurface(assets.saveRasterTileSurface(surface)).snapshot())
        } finally { bitmap.recycle() }
    }

    private fun fromItsTiles(page: InkPage, output: PixelTileSurfaceSnapshot): PixelTileSnapshotPixels {
        val surface = requireNotNull(assets.composeRasterLayerTiles(page, "ink", output))
        return pixels(assets.loadRasterTileSurface(assets.saveRasterTileSurface(surface)).snapshot())
    }

    private class PixelTileSnapshotPixels(val values: IntArray)

    private fun pixels(snapshot: PixelTileSurfaceSnapshot) =
        PixelTileSnapshotPixels(IntArray(width * height) { snapshot.pixelAt(it % width, it / width) })

    private fun filtered(source: PixelTileSurfaceSnapshot, effect: RasterImageFilter.Effect) =
        RasterImageFilter.apply(source, effect).also { it.shareTilesEqualTo(source) }

    private fun assertSameLayer(effect: RasterImageFilter.Effect) {
        val source = layer()
        val (page, _) = page(assets.saveRasterTileSurface(source))
        val output = filtered(source.snapshot(), effect).snapshot()

        val saved = fromItsTiles(page, output)
        val expected = pixels(output)
        for (index in expected.values.indices) {
            assertEquals("$effect at ${index % width},${index / width}", expected.values[index], saved.values[index])
        }
        // Where the old way kept the pixel exactly, both ways agree; it could round half-covered pixels.
        val old = throughABitmap(page, output)
        var differing = 0
        for (index in expected.values.indices) {
            if (old.values[index] == saved.values[index]) continue
            differing++
            assertTrue("$effect differs at a fully covered pixel ${index % width},${index / width}",
                expected.values[index] ushr 24 in 1..254)
            for (shift in intArrayOf(16, 8, 0)) {
                val a = old.values[index] ushr shift and 0xff; val b = saved.values[index] ushr shift and 0xff
                assertTrue("$effect rounding at ${index % width},${index / width}", kotlin.math.abs(a - b) <= 1)
            }
        }
        println("$effect: ${expected.values.size - differing} of ${expected.values.size} pixels identical to the old way, $differing differ by one step of rounding")
    }

    @Test fun noiseSavesTheLayerItWorkedOut() = assertSameLayer(RasterImageFilter.Effect.Noise(sigma = 2f))

    @Test fun gaussianBlurSavesTheLayerItWorkedOut() = assertSameLayer(RasterImageFilter.Effect.GaussianBlur(sigma = 3f))

    @Test fun tilesTheFilterLeftAloneAreTheLayersOwn() {
        val source = layer()
        val snapshot = source.snapshot()
        // Only the top-left tile is selected.
        val selection = MaskTileSurface(width, height).apply {
            beginWrite("selection").use { write ->
                write.replaceAlpha(PixelRect(0, 0, 40, 40), ByteArray(40 * 40) { -1 }); write.commit().close()
            }
        }.snapshot()
        val output = RasterImageFilter.apply(snapshot, RasterImageFilter.Effect.GaussianBlur(sigma = 3f), selection)
        val shared = output.shareTilesEqualTo(snapshot)

        assertEquals(snapshot.tileCount - 1, shared)
        assertNotSame(source.publishedTile(PixelTileKey(0, 0))?.pixels, output.publishedTile(PixelTileKey(0, 0))?.pixels)
        assertSame(source.publishedTile(PixelTileKey(3, 3))?.pixels, output.publishedTile(PixelTileKey(3, 3))?.pixels)
        // Shared under the output's own generation, so a cache following the output sees a new tile.
        assertNotSame(source.publishedTile(PixelTileKey(3, 3))?.id, output.publishedTile(PixelTileKey(3, 3))?.id)
        for (y in 0 until height step 3) for (x in 0 until width step 3) {
            if (x >= 64 || y >= 64) assertEquals(snapshot.pixelAt(x, y), output.snapshot().pixelAt(x, y))
        }
    }

    @Test fun savingTakesTheFilteredTilesWithoutCopyingThem() {
        val source = layer()
        val (page, _) = page(assets.saveRasterTileSurface(source))
        val output = filtered(source.snapshot(), RasterImageFilter.Effect.Noise(sigma = 2f))
        val surface = requireNotNull(assets.composeRasterLayerTiles(page, "ink", output.snapshot()))
        for (key in output.snapshot().tileKeys) assertSame(output.publishedTile(key)?.pixels, surface.publishedTile(key)?.pixels)
        assertEquals(output.snapshot().tileKeys, surface.snapshot().tileKeys)
    }

    @Test fun aRotatedLayerOrACroppedPageStillGoesThroughABitmap() {
        val source = layer()
        val reference = assets.saveRasterTileSurface(source)
        assertNull(assets.composeRasterLayerTiles(page(reference, rotation = 1).first, "ink", source.snapshot()))
        assertNull(assets.composeRasterLayerTiles(page(reference, crop = PageCrop(.1f, 0f, 1f, 1f)).first, "ink", source.snapshot()))
        assertNotNull(assets.composeRasterLayerTiles(page(reference).first, "ink", source.snapshot()))
    }

    @Test fun undoAndRedoReadBothSidesBackFromDisk() {
        val source = layer()
        val before = assets.saveRasterTileSurface(source)
        val (page, _) = page(before)
        val output = filtered(source.snapshot(), RasterImageFilter.Effect.GaussianBlur(sigma = 3f))
        val after = assets.saveRasterTileSurface(requireNotNull(assets.composeRasterLayerTiles(page, "ink", output.snapshot())))
        val edit = RasterLayerFilterEdit("ink", before, 0, after)
        val filteredPage = requireNotNull(edit.apply(page, false))
        val undone = requireNotNull(edit.apply(filteredPage, true))

        fun shown(p: InkPage) = pixels(assets.renderRasterLayerSurface(p, "ink", width).snapshot()).values
        assertTrue(shown(undone).contentEquals(pixels(source.snapshot()).values))
        assertTrue(shown(filteredPage).contentEquals(pixels(output.snapshot()).values))
    }

    @Test fun theOldLayerIsKeptForUndoWithoutBeingReadAgain() {
        val reference = assets.saveRasterTileSurface(layer())
        assertEquals(reference, assets.reserveRasterTileSurface(reference))
        assets.releaseRasterTileReservation(reference)
        assertTrue(runCatching { assets.reserveRasterTileSurface(reference.copy(revision = reference.revision + 1)) }
            .exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun aSecondPreviewWaitsForRoomBesideTheFirst() {
        val layer = 35L shl 20
        assertTrue(FilterPreviewMemory.fits(layer, limit = 192L shl 20, used = 100L shl 20))
        assertFalse(FilterPreviewMemory.fits(layer, limit = 192L shl 20, used = 150L shl 20))
    }
}
