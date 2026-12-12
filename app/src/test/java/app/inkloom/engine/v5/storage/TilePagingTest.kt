package app.inkloom.engine.v5.storage

import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.TileResidency
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Layer tiles leave memory and come back as they were; a tile with no copy on disk never just goes. */
class TilePagingTest {
    @get:Rule val temporary = TemporaryFolder()

    private val width = 300
    private val height = 200

    companion object {
        /** One swap area for every test in this process, as in the app. */
        private val swapDirectory = File(System.getProperty("java.io.tmpdir"), "inkloom-tile-swap-tests")
    }

    @Before fun swapArea() {
        TileResidency.configure(swapDirectory, Long.MAX_VALUE / 4)
        TileResidency.failSwapWritesForTests = false
    }

    @After fun writesWork() {
        TileResidency.failSwapWritesForTests = false
    }

    private fun color(x: Int, y: Int) = (0xff shl 24) or ((x * 7 and 0xff) shl 16) or ((y * 5 and 0xff) shl 8) or (x + y and 0xff)

    private fun painted(format: PixelTileFormat = PixelTileFormat.PREMULTIPLIED_SRGB_8888, shift: Int = 0) =
        PixelTileSurface(width, height, tileSize = 64, pixelFormat = format).apply {
            beginWrite("fixture").run {
                for (y in 0 until height step 2) for (x in 0 until width step 3) setPixel(x, y, color(x + shift, y))
                commit().close()
            }
        }

    private fun pixels(snapshot: PixelTileSurfaceSnapshot) = IntArray(width * height) { snapshot.pixelAt(it % width, it / width) }

    private fun f16(snapshot: PixelTileSurfaceSnapshot) = LongArray(width * height) { snapshot.packedF16At(it % width, it / width) }

    private fun allOut(snapshot: PixelTileSurfaceSnapshot) = snapshot.tileKeys.none { snapshot.tilePixelsAt(it)!!.isResident }

    private fun store() = PixelTileArchiveStore(temporary.newFolder(), DecodedTileCache(), pageable = true)

    @Test fun aSavedLayerLeavesMemoryAndComesBackPixelForPixel() {
        val store = store()
        val original = painted()
        val expected = pixels(original.snapshot())
        val loaded = store.load(store.save(original.snapshot())).snapshot()

        TileResidency.trim(0L)

        assertTrue("every tile was read from a blob, so every tile can go", allOut(loaded))
        assertArrayEquals(expected, pixels(loaded))
    }

    @Test fun aHighPrecisionLayerComesBackBitForBit() {
        val store = store()
        val original = painted(PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16)
        val expected = f16(original.snapshot())
        val loaded = store.load(store.save(original.snapshot())).snapshot()

        TileResidency.trim(0L)

        assertTrue(allOut(loaded))
        assertArrayEquals(expected, f16(loaded))
    }

    @Test fun anUnsavedLayerGoesToTheSwapAreaAndComesBack() {
        val surface = painted(shift = 11)
        val snapshot = surface.snapshot()
        val expected = pixels(snapshot)

        TileResidency.trim(0L)
        TileResidency.awaitSwap()

        assertTrue("written to the swap area, then let go", allOut(snapshot))
        assertArrayEquals(expected, pixels(snapshot))
    }

    @Test fun anUnsavedTileIsNeverDroppedWhenItCannotBeWritten() {
        val surface = painted(shift = 23)
        val snapshot = surface.snapshot()
        val expected = pixels(snapshot)
        TileResidency.failSwapWritesForTests = true

        TileResidency.trim(0L)
        TileResidency.awaitSwap()

        assertTrue("no copy on disk, so every tile stays", snapshot.tileKeys.all { snapshot.tilePixelsAt(it)!!.isResident })
        assertTrue(snapshot.tileKeys.all { snapshot.tilePixelsAt(it)!!.backing == null })
        assertArrayEquals(expected, pixels(snapshot))
    }

    @Test fun undoAndRedoAreRightAfterBothSidesLeftMemory() {
        val store = store()
        val surface = store.load(store.save(painted().snapshot()))
        val before = pixels(surface.snapshot())
        val record = surface.beginWrite("stroke").run {
            for (x in 40 until 220) setPixel(x, 70, 0xff102030.toInt())
            commit()
        }
        val after = pixels(surface.snapshot())

        TileResidency.trim(0L)
        TileResidency.awaitSwap()
        val touched = record.deltaInfo.map { it.key }
        assertTrue(touched.isNotEmpty())
        assertTrue("the old tiles came from blobs, the new ones went to the swap area",
            record.deltas().all { delta -> listOfNotNull(delta.before, delta.after).none { it.tile.isResident } })

        surface.apply(record, PixelTileSurface.HistoryDirection.UNDO)
        assertArrayEquals(before, pixels(surface.snapshot()))
        TileResidency.trim(0L)
        TileResidency.awaitSwap()
        surface.apply(record, PixelTileSurface.HistoryDirection.REDO)
        assertArrayEquals(after, pixels(surface.snapshot()))
        record.close()
    }

    @Test fun aSharedTileLeavesOnceAndComesBackForEverySharer() {
        val store = store()
        val layer = store.load(store.save(painted().snapshot()))
        val composite = PixelTileSurface(width, height, tileSize = 64)
        composite.shareTiles(layer.snapshot(), layer.snapshot().tileKeys)
        val key = PixelTileKey(1, 1)
        assertSame(layer.snapshot().tilePixelsAt(key), composite.snapshot().tilePixelsAt(key))

        TileResidency.trim(0L)
        assertFalse(composite.snapshot().tilePixelsAt(key)!!.isResident)

        assertEquals(layer.snapshot().pixelAt(100, 100), composite.snapshot().pixelAt(100, 100))
        assertTrue("read back once, for both", layer.snapshot().tilePixelsAt(key)!!.isResident)
    }

    @Test fun aBlobATileStillNeedsSurvivesCollection() {
        val store = store()
        val manifest = store.save(painted(shift = 5).snapshot())
        val loaded = store.load(manifest).snapshot()
        val expected = pixels(loaded)
        TileResidency.trim(0L)

        // No document refers to the layer any more, but its tiles still come back from the blobs.
        store.garbageCollect(emptyList())

        assertArrayEquals(expected, pixels(loaded))
    }

    @Test fun aReadOfTheSameBlobTakesTheTileWithoutReadingItAgain() {
        val decoded = DecodedTileCache()
        val store = PixelTileArchiveStore(temporary.newFolder(), decoded, pageable = true)
        val manifest = store.save(painted().snapshot())
        val first = store.load(manifest).snapshot()
        TileResidency.trim(0L)

        val second = store.load(manifest).snapshot()

        assertTrue("found again while out of memory, and not read back for it", allOut(second))
        assertArrayEquals(pixels(first), pixels(second))
    }
}
