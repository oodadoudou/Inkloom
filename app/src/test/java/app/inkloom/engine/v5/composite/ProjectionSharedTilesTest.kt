package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** A page-wide layer must not be held twice: once as itself and once as the composite of itself. */
class ProjectionSharedTilesTest {
    private val first = PixelTileKey(0, 0)
    private val second = PixelTileKey(2, 0)

    private fun layer(vararg pixels: Pair<Pair<Int, Int>, Int>) = PixelTileSurface(256, 128, tileSize = 64).also { surface ->
        surface.beginWrite("fixture").run {
            pixels.forEach { (at, colour) -> setPixel(at.first, at.second, colour) }
            commit().close()
        }
    }

    private fun PixelTileSurfaceSnapshot.tile(key: PixelTileKey): IntArray? = readRgba8Tile(key) { it }

    @Test fun aLayerAloneAtATileIsShownAsItsOwnTile() {
        val wash = layer((10 to 10) to 0xff204060.toInt(), (130 to 10) to 0xff204060.toInt())
        val lines = layer((12 to 12) to 0x80000000.toInt())
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)

        val shown = cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot()), PixelLayerProjectionInput("lines", lines.snapshot()))).snapshot

        assertSame("only the wash is here", wash.snapshot().tile(second), shown.tile(second))
        assertNotSame("two layers meet here", wash.snapshot().tile(first), shown.tile(first))
        assertEquals(0xff204060.toInt(), shown.pixelAt(130, 10))
        assertEquals(0xff204060.toInt(), shown.pixelAt(10, 10))
        assertNotEquals(0, shown.pixelAt(12, 12) ushr 24)
    }

    @Test fun aSharedTileHasAGenerationOfTheProjectionsOwn() {
        val wash = layer((130 to 10) to 0xff204060.toInt())
        val other = layer((130 to 10) to 0xff909090.toInt())
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)

        val withWash = cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot()))).snapshot
        val withOther = cache.update(listOf(PixelLayerProjectionInput("other", other.snapshot()))).snapshot

        // Whatever the two layers' own generations are, what is on screen is told apart.
        assertNotEquals(withWash.generationAt(second), withOther.generationAt(second))
        assertEquals(0xff909090.toInt(), withOther.pixelAt(130, 10))
        assertSame(other.snapshot().tile(second), withOther.tile(second))
    }

    @Test fun anythingThatChangesTheLayersLookIsComposited() {
        val wash = layer((130 to 10) to 0xff204060.toInt())
        val source = wash.snapshot()
        fun shown(input: PixelLayerProjectionInput) = PixelLayerProjectionCache(256, 128, tileSize = 64).update(listOf(input)).snapshot

        val faded = shown(PixelLayerProjectionInput("wash", source, opacity = .5f))
        val multiplied = shown(PixelLayerProjectionInput("wash", source, blendMode = PixelBlendMode.MULTIPLY))

        assertNotSame(source.tile(second), faded.tile(second))
        assertEquals(0x80, faded.pixelAt(130, 10) ushr 24)
        assertNotSame(source.tile(second), multiplied.tile(second))
        assertEquals(0xff204060.toInt(), source.pixelAt(130, 10))
    }

    @Test fun paintingOverASharedTileLeavesTheLayerAlone() {
        val wash = layer((130 to 10) to 0xff204060.toInt())
        val lines = PixelTileSurface(256, 128, tileSize = 64)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        fun inputs() = listOf(PixelLayerProjectionInput("wash", wash.snapshot()), PixelLayerProjectionInput("lines", lines.snapshot()))
        val washTile = wash.snapshot().tile(second)
        assertSame(washTile, cache.update(inputs()).snapshot.tile(second))

        lines.beginWrite("stroke").run { setPixel(130, 10, 0xff000000.toInt()); commit().close() }
        val painted = cache.update(inputs())

        assertEquals(1, painted.recomposedTileCount)
        assertNotSame(washTile, painted.snapshot.tile(second))
        assertEquals(0xff000000.toInt(), painted.snapshot.pixelAt(130, 10))
        assertEquals("the layer under the stroke is untouched", 0xff204060.toInt(), wash.snapshot().pixelAt(130, 10))
        assertSame(washTile, wash.snapshot().tile(second))

        // Erasing the stroke again shows the wash's own tile once more.
        lines.beginWrite("undo").run { setPixel(130, 10, 0); commit().close() }
        assertSame(washTile, cache.update(inputs()).snapshot.tile(second))
    }

    @Test fun aLiveStrokeElsewhereKeepsTheSharedTile() {
        val wash = layer((10 to 10) to 0xff204060.toInt(), (130 to 10) to 0xff204060.toInt())
        val stroke = layer((12 to 12) to 0xffff0000.toInt())
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        val resting = cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot()))).snapshot

        val painting = cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot(), activeDelta = stroke.snapshot()))).snapshot

        // Away from the pen nothing is copied, and what is on screen there is not replaced.
        assertSame(wash.snapshot().tile(second), painting.tile(second))
        assertEquals(resting.generationAt(second), painting.generationAt(second))
        // Under the pen the stroke is composited over the layer, which itself stays as it was.
        assertNotSame(wash.snapshot().tile(first), painting.tile(first))
        assertEquals(0xffff0000.toInt(), painting.pixelAt(12, 12))
        assertEquals(0xff204060.toInt(), painting.pixelAt(10, 10))
        assertEquals(0, wash.snapshot().pixelAt(12, 12))

        val lifted = cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot()))).snapshot
        assertSame(wash.snapshot().tile(first), lifted.tile(first))
        assertEquals(resting.generationAt(second), lifted.generationAt(second))
    }

    @Test fun hidingTheOnlyLayerClearsItsSharedTile() {
        val wash = layer((130 to 10) to 0xff204060.toInt())
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot())))

        val hidden = cache.update(listOf(PixelLayerProjectionInput("wash", wash.snapshot(), visible = false))).snapshot

        assertNull(hidden.generationAt(second))
        assertEquals(0, hidden.pixelAt(130, 10))
        assertEquals(0xff204060.toInt(), wash.snapshot().pixelAt(130, 10))
    }

    @Test fun aTileThatReachesPastThePageEdgeIsComposited() {
        // 200 px wide with 64 px tiles: the fourth column is cut by the page edge.
        val wash = PixelTileSurface(200, 128, tileSize = 64).also { surface ->
            surface.beginWrite("fixture").run { setPixel(195, 10, 0xff204060.toInt()); setPixel(10, 10, 0xff204060.toInt()); commit().close() }
        }
        val shown = PixelLayerProjectionCache(200, 128, tileSize = 64).update(listOf(PixelLayerProjectionInput("wash", wash.snapshot()))).snapshot

        assertNotSame(wash.snapshot().tile(PixelTileKey(3, 0)), shown.tile(PixelTileKey(3, 0)))
        assertSame(wash.snapshot().tile(first), shown.tile(first))
        assertEquals(0xff204060.toInt(), shown.pixelAt(195, 10))
    }
}
