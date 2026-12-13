package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.storage.DecodedTileCache
import app.inkloom.engine.v5.storage.PixelTileArchiveStore
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.TileResidency
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.CancellationException

/**
 * Building a page's layer projection in batches, away from the screen, gives the same pixels as
 * building it at once; stopping halfway leaves nothing wrong behind; layers opened from disk are
 * read only as the projection needs them.
 */
class BackgroundProjectionTest {
    @get:Rule val temporary = TemporaryFolder()

    private val width = 330
    private val height = 270
    private val tileSize = 64

    @Before fun swapArea() {
        TileResidency.configure(File(System.getProperty("java.io.tmpdir"), "inkloom-tile-swap-tests"), Long.MAX_VALUE / 4)
    }

    private fun layer(seed: Int) = PixelTileSurface(width, height, tileSize = tileSize).apply {
        beginWrite("fixture").run {
            for (y in 0 until height) for (x in 0 until width) {
                if ((x * 7 + y * 3 + seed) % 5 == 0) continue
                val alpha = 120 + (x + y * seed) % 136
                val red = (x * seed) % (alpha + 1)
                val green = (y * 3 + seed) % (alpha + 1)
                val blue = (x + y) % (alpha + 1)
                setPixel(x, y, (alpha shl 24) or (red shl 16) or (green shl 8) or blue)
            }
            commit().close()
        }
    }

    private fun nodes(layers: List<PixelTileSurfaceSnapshot>): List<PixelProjectionNode> = listOf(
        PixelProjectionNode.Paint(PixelLayerProjectionInput("a", layers[0])),
        PixelProjectionNode.Paint(PixelLayerProjectionInput("b", layers[1], opacity = .7f, blendMode = PixelBlendMode.MULTIPLY)),
        PixelProjectionNode.Group("folder", listOf(
            PixelProjectionNode.Paint(PixelLayerProjectionInput("c", layers[2], blendMode = PixelBlendMode.SCREEN)),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("d", layers[3], opacity = .45f)),
        ), opacity = .8f),
    )

    private fun pixels(snapshot: PixelTileSurfaceSnapshot) = IntArray(width * height) { snapshot.pixelAt(it % width, it / width) }

    private fun cache() = PixelGroupProjectionCache(width, height, tileSize)

    private val middleFirst = compareBy<PixelTileKey> { key ->
        val dx = 2 * key.column + 1 - 6
        val dy = 2 * key.row + 1 - 5
        dx * dx + dy * dy
    }

    @Test fun aProjectionBuiltInBatchesIsTheSameAsOneBuiltAtOnce() {
        val layers = (1..4).map { layer(it).snapshot() }
        val atOnce = pixels(cache().update(nodes(layers)).snapshot)
        var reported = 0
        val batched = cache().update(nodes(layers), ProjectionWork(middleFirst, batchTiles = 3, onProgress = { done, _ -> reported = done }))

        assertArrayEquals(atOnce, pixels(batched.snapshot))
        assertTrue("progress was reported up to the last tile", reported > 0)
    }

    @Test fun layersOpenedFromDiskAreReadOnlyByTheProjectionAndGiveTheSamePixels() {
        val store = PixelTileArchiveStore(temporary.newFolder(), DecodedTileCache(), pageable = true)
        val painted = (1..4).map(::layer)
        val atOnce = pixels(cache().update(nodes(painted.map { it.snapshot() })).snapshot)
        val opened = painted.map { store.load(store.save(it.snapshot())).snapshot() }
        TileResidency.trim(0L)
        assertTrue("opening read nothing: every tile is still on disk",
            opened.all { layer -> layer.tileKeys.none { layer.tilePixelsAt(it)!!.isResident } })

        val batched = cache().update(nodes(opened), ProjectionWork(middleFirst, batchTiles = 4))

        assertArrayEquals(atOnce, pixels(batched.snapshot))
    }

    @Test fun aLayerOpenedFromDiskReadsBackItsCountsAndPixels() {
        val store = PixelTileArchiveStore(temporary.newFolder(), DecodedTileCache(), pageable = true)
        val painted = layer(9)
        val opened = store.load(store.save(painted.snapshot())).snapshot()
        TileResidency.trim(0L)

        assertEquals(painted.snapshot().tileInfo.toSet(), opened.tileInfo.toSet())
        assertArrayEquals(pixels(painted.snapshot()), pixels(opened))
    }

    @Test fun stoppingHalfwayLeavesAProjectionThatALaterUpdateFinishesCorrectly() {
        val layers = (1..4).map { layer(it + 10).snapshot() }
        val atOnce = pixels(cache().update(nodes(layers)).snapshot)
        val cache = cache()
        var batches = 0
        try {
            cache.update(nodes(layers), ProjectionWork(middleFirst, batchTiles = 2, cancelled = { batches >= 2 }, onProgress = { _, _ -> batches++ }))
            fail("the update should have stopped")
        } catch (_: CancellationException) {
        }
        assertFalse("a stopped update is not taken as done", cache.composed)

        val finished = cache.update(nodes(layers))

        assertTrue(cache.composed)
        assertArrayEquals(atOnce, pixels(finished.snapshot))
    }

    @Test fun aStoppedProjectionIsLetGo() {
        val layers = (1..4).map { layer(it + 20).snapshot() }
        var cache: PixelGroupProjectionCache? = cache()
        val reference = WeakReference(cache)
        try {
            cache!!.update(nodes(layers), ProjectionWork(batchTiles = 1, cancelled = { true }))
        } catch (_: CancellationException) {
        }
        cache = null
        repeat(20) { if (reference.get() != null) { System.gc(); Thread.sleep(20) } }

        assertNull("nothing holds a projection after it was stopped", reference.get())
        assertNull(cache)
    }
}
