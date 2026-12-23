package app.inkloom.engine.v5.composite

import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelLayerProjectionCacheTest {
    @Test fun unchangedDependenciesReuseEveryProjectionTileGeneration() {
        val bottom = layerSurface(0xff0000ff.toInt(), 10, 10)
        val top = layerSurface(0x80800000.toInt(), 10, 10)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        val layers = listOf(
            PixelLayerProjectionInput("bottom", bottom.snapshot()),
            PixelLayerProjectionInput("top", top.snapshot()),
        )

        val first = cache.update(layers)
        val generations = first.snapshot.tileInfo.associate { it.key to it.generation }
        val second = cache.update(layers)

        assertEquals(1, first.recomposedTileCount)
        assertEquals(0, second.recomposedTileCount)
        assertEquals(1, second.reusedTileCount)
        assertEquals(generations, second.snapshot.tileInfo.associate { it.key to it.generation })
        assertEquals(0xff80007f.toInt(), second.snapshot.pixelAt(10, 10))
    }

    @Test fun aLayerThatCoversATileIsShownAsItIsAndUncoveredAgainWhenHidden() {
        fun filled(argb: Int) = PixelTileSurface(256, 128, tileSize = 64).also { surface ->
            surface.beginWrite("fill").run {
                for (column in 0..3) for (row in 0..1) editTile(PixelTileKey(column, row)) { pixels, _ -> pixels.fill(argb) }
                commit().close()
            }
        }
        val bottom = filled(0xff0000ff.toInt()); val top = filled(0xffff0000.toInt())
        top.beginWrite("a hole").run { setPixel(70, 3, 0); commit().close() }
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        fun shown(topVisible: Boolean) = cache.update(listOf(PixelLayerProjectionInput("bottom", bottom.snapshot()),
            PixelLayerProjectionInput("top", top.snapshot(), visible = topVisible))).snapshot
        val covered = shown(true)
        org.junit.Assert.assertSame(top.snapshot().tilePixelsAt(PixelTileKey(0, 0)), covered.tilePixelsAt(PixelTileKey(0, 0)))
        assertEquals("the hole shows what is below", 0xff0000ff.toInt(), covered.pixelAt(70, 3))
        assertEquals(0xffff0000.toInt(), covered.pixelAt(71, 3))
        assertEquals(0xff0000ff.toInt(), shown(false).pixelAt(10, 10))
        assertEquals(0xffff0000.toInt(), shown(true).pixelAt(10, 10))
    }

    @Test fun anUpdateOfManyTilesInPartsGivesTheSamePicture() {
        fun striped(argb: Int) = PixelTileSurface(1024, 1024, tileSize = 64).also { surface ->
            surface.beginWrite("stripes").run {
                for (column in 0..15) for (row in 0..15) editTile(PixelTileKey(column, row)) { pixels, stride -> for (i in pixels.indices) if (i % stride > row) pixels[i] = argb }
                commit().close()
            }
        }
        val bottom = striped(0xff0000ff.toInt()); val top = striped(0x80800000.toInt())
        val cache = PixelLayerProjectionCache(1024, 1024, tileSize = 64)
        val inputs = listOf(PixelLayerProjectionInput("bottom", bottom.snapshot()), PixelLayerProjectionInput("top", top.snapshot()))
        val whole = cache.update(inputs)
        assertEquals(256, whole.recomposedTileCount)
        assertEquals(0xff80007f.toInt(), whole.snapshot.pixelAt(63, 1023))
        assertEquals(0, whole.snapshot.pixelAt(0, 1023))
        assertEquals("nothing is left to do", 0, cache.update(inputs).recomposedTileCount)
    }

    @Test fun aStrokeRecomposesOnlyTheTilesItCrossesWhenItStartsAndEnds() {
        fun filled(argb: Int) = PixelTileSurface(256, 128, tileSize = 64).also { surface ->
            surface.beginWrite("fill").run {
                for (column in 0..3) for (row in 0..1) editTile(PixelTileKey(column, row)) { pixels, _ -> pixels.fill(argb) }
                commit().close()
            }
        }
        val bottom = filled(0xff0000ff.toInt()); val top = filled(0xffff0000.toInt())
        val delta = layerSurface(0xff00ff00.toInt(), 10, 10)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        fun update(stroke: Boolean, blend: PixelActiveDeltaBlend = PixelActiveDeltaBlend.SOURCE_OVER, onto: Int = 1) =
            cache.update(listOf(bottom, top).mapIndexed { index, surface ->
                PixelLayerProjectionInput("layer$index", surface.snapshot(), opacity = if (index == 1) .5f else 1f, clipToBaseBelow = index == 1,
                    activeDelta = if (stroke && index == onto) delta.snapshot() else null,
                    activeDeltaBlend = if (stroke && index == onto) blend else PixelActiveDeltaBlend.SOURCE_OVER,
                    activeDeltaComposite = if (stroke && index == onto) app.inkloom.engine.v5.surface.StrokeComposite(app.inkloom.brushpresetv5.BrushBlendMode.MULTIPLY) else app.inkloom.engine.v5.surface.StrokeComposite.NORMAL)
            })
        assertEquals(8, update(stroke = false).recomposedTileCount)
        val before = cache.snapshot.pixelAt(10, 10)
        assertEquals("start", 1, update(stroke = true).recomposedTileCount)
        assertNotEquals(before, cache.snapshot.pixelAt(10, 10))
        assertEquals("end", 1, update(stroke = false).recomposedTileCount)
        assertEquals(before, cache.snapshot.pixelAt(10, 10))
        assertEquals("erasing", 1, update(stroke = true, blend = PixelActiveDeltaBlend.DESTINATION_OUT).recomposedTileCount)
        update(stroke = false)
        assertEquals("on the layer below", 1, update(stroke = true, onto = 0).recomposedTileCount)
    }

    @Test fun changingOneLayerTileRecompositesOnlyItsProjectionTile() {
        val bottom = PixelTileSurface(256, 128, tileSize = 64)
        bottom.beginWrite("two bottom tiles").run {
            setPixel(10, 10, 0xff0000ff.toInt())
            setPixel(130, 10, 0xff0000ff.toInt())
            commit().close()
        }
        val top = PixelTileSurface(256, 128, tileSize = 64)
        top.beginWrite("two top tiles").run {
            setPixel(10, 10, 0x80800000.toInt())
            setPixel(130, 10, 0x80800000.toInt())
            commit().close()
        }
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        fun inputs() = listOf(
            PixelLayerProjectionInput("bottom", bottom.snapshot()),
            PixelLayerProjectionInput("top", top.snapshot()),
        )
        val initial = cache.update(inputs()).snapshot
        val untouchedBefore = initial.tileInfo.single { it.key == PixelTileKey(2, 0) }.generation

        top.beginWrite("change one top tile").run {
            setPixel(10, 10, 0x80008000.toInt())
            commit().close()
        }
        val updated = cache.update(inputs())

        assertEquals(1, updated.recomposedTileCount)
        assertEquals(1, updated.reusedTileCount)
        assertNotEquals(0xff80007f.toInt(), updated.snapshot.pixelAt(10, 10))
        assertEquals(0xff80007f.toInt(), updated.snapshot.pixelAt(130, 10))
        assertEquals(
            untouchedBefore,
            updated.snapshot.tileInfo.single { it.key == PixelTileKey(2, 0) }.generation,
        )
    }

    @Test fun activeSparseDeltaIsProjectedWithoutMaterializingOrMutatingTheLayer() {
        val backdrop = PixelTileSurface(256, 128, tileSize = 64)
        val delta = layerSurface(0xffff0000.toInt(), 10, 10)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)

        val first = cache.update(listOf(PixelLayerProjectionInput(
            layerId = "paint",
            pixels = backdrop.snapshot(),
            opacity = .5f,
            activeDelta = delta.snapshot(),
        )))

        assertEquals(1, first.recomposedTileCount)
        assertTrue(first.snapshot.pixelAt(10, 10) != 0)
        assertEquals("Active presentation must not mutate committed truth", 0, backdrop.pixelAt(10, 10))

        delta.beginWrite("next active tile").run { setPixel(130, 10, 0xff00ff00.toInt()); commit().close() }
        val second = cache.update(listOf(PixelLayerProjectionInput(
            layerId = "paint",
            pixels = backdrop.snapshot(),
            opacity = .5f,
            activeDelta = delta.snapshot(),
        )))
        assertEquals(1, second.recomposedTileCount)
        assertEquals(1, second.reusedTileCount)
    }

    @Test fun activeEraseAndSourceAtopUseTheSameTileProjectionContractAsPublication() {
        val backdrop = layerSurface(0x80800000.toInt(), 10, 10)
        val coverage = layerSurface(0x80ffffff.toInt(), 10, 10)

        val erased = PixelLayerProjectionCache(256, 128, tileSize = 64).update(listOf(
            PixelLayerProjectionInput(
                "erase",
                backdrop.snapshot(),
                activeDelta = coverage.snapshot(),
                activeDeltaBlend = PixelActiveDeltaBlend.DESTINATION_OUT,
            ),
        )).snapshot.pixelAt(10, 10)
        val atop = PixelLayerProjectionCache(256, 128, tileSize = 64).update(listOf(
            PixelLayerProjectionInput(
                "alpha-lock",
                backdrop.snapshot(),
                activeDelta = coverage.snapshot(),
                activeDeltaBlend = PixelActiveDeltaBlend.SOURCE_ATOP,
            ),
        )).snapshot.pixelAt(10, 10)

        assertEquals(63, erased ushr 24)
        assertEquals("Source-atop must preserve the backdrop alpha", 128, atop ushr 24)
    }

    @Test fun removingTheLastSourcePixelInvalidatesAndPrunesTheOldProjectionTile() {
        val layer = layerSurface(0xffffffff.toInt(), 70, 10)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        cache.update(listOf(PixelLayerProjectionInput("paint", layer.snapshot())))
        assertEquals(1, cache.snapshot.tileCount)

        layer.beginWrite("erase source").run { setPixel(70, 10, 0); commit().close() }
        val update = cache.update(listOf(PixelLayerProjectionInput("paint", layer.snapshot())))

        assertEquals(1, update.recomposedTileCount)
        assertEquals(0, update.snapshot.tileCount)
        assertEquals(0, update.snapshot.pixelAt(70, 10))
    }

    @Test fun masksAndClippingBaseAlphaAreAppliedWithoutMutatingEitherLayer() {
        val base = layerSurface(0x80808080.toInt(), 10, 10)
        val clipped = layerSurface(0xffff0000.toInt(), 10, 10)
        val mask = MaskTileSurface(256, 128, tileSize = 64).also { surface ->
            surface.beginWrite("half mask").run { setAlpha(10, 10, 128); commit().close() }
        }
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)

        val update = cache.update(listOf(
            PixelLayerProjectionInput("base", base.snapshot()),
            PixelLayerProjectionInput(
                layerId = "clipped",
                pixels = clipped.snapshot(),
                mask = mask.snapshot(),
                clipToBaseBelow = true,
            ),
        ))

        val result = update.snapshot.pixelAt(10, 10)
        assertEquals(160, result ushr 24)
        assertTrue((result ushr 16 and 0xff) > (result and 0xff))
        assertEquals(0x80808080.toInt(), base.pixelAt(10, 10))
        assertEquals(0xffff0000.toInt(), clipped.pixelAt(10, 10))
    }

    @Test fun layerOpacityOrVisibilityInvalidatesOnlyTilesOwnedByThatLayer() {
        val left = layerSurface(0xffff0000.toInt(), 10, 10)
        val right = layerSurface(0xff0000ff.toInt(), 130, 10)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        cache.update(listOf(
            PixelLayerProjectionInput("left", left.snapshot()),
            PixelLayerProjectionInput("right", right.snapshot()),
        ))

        val opacityUpdate = cache.update(listOf(
            PixelLayerProjectionInput("left", left.snapshot(), opacity = .5f),
            PixelLayerProjectionInput("right", right.snapshot()),
        ))
        assertEquals(1, opacityUpdate.recomposedTileCount)
        assertEquals(1, opacityUpdate.reusedTileCount)

        val hiddenUpdate = cache.update(listOf(
            PixelLayerProjectionInput("left", left.snapshot(), visible = false),
            PixelLayerProjectionInput("right", right.snapshot()),
        ))
        assertEquals(1, hiddenUpdate.recomposedTileCount)
        assertEquals(0, hiddenUpdate.snapshot.pixelAt(10, 10))
        assertEquals(0xff0000ff.toInt(), hiddenUpdate.snapshot.pixelAt(130, 10))
    }

    @Test fun changingOneMaskTileInvalidatesOnlyOverlappingProjectionTiles() {
        val left = layerSurface(0xffff0000.toInt(), 10, 10)
        val right = layerSurface(0xff0000ff.toInt(), 130, 10)
        val mask = MaskTileSurface(128, 64, tileSize = 64, initialDefaultAlpha = 255)
        val cache = PixelLayerProjectionCache(256, 128, tileSize = 64)
        fun inputs() = listOf(
            PixelLayerProjectionInput("left", left.snapshot(), mask = mask.snapshot()),
            PixelLayerProjectionInput("right", right.snapshot(), mask = mask.snapshot()),
        )
        cache.update(inputs())

        // Nearest-neighbour sampling maps destination pixel centre (10.5, 10.5) to (5, 5)
        // on this half-resolution mask.
        mask.beginWrite("hide left point").run { setAlpha(5, 5, 0); commit().close() }
        val update = cache.update(inputs())

        assertEquals(1, update.recomposedTileCount)
        assertEquals(1, update.reusedTileCount)
        assertEquals(0, update.snapshot.pixelAt(10, 10))
        assertEquals(0xff0000ff.toInt(), update.snapshot.pixelAt(130, 10))
    }

    @Test fun cachedUnderlayMatchesFreshProjectionAfterTopAndMiddleLayerChanges() {
        val surfaces = MutableList(10) { index ->
            layerSurface(
                0x30000000 or ((index * 23) shl 16) or ((index * 17) shl 8) or (index * 11),
                10,
                10,
            )
        }
        fun inputs() = surfaces.mapIndexed { index, surface ->
            PixelLayerProjectionInput(
                layerId = "layer-$index",
                pixels = surface.snapshot(),
                blendMode = if (index % 3 == 0) PixelBlendMode.MULTIPLY else PixelBlendMode.NORMAL,
            )
        }
        val cached = PixelLayerProjectionCache(256, 128, tileSize = 64)
        cached.update(inputs())

        surfaces.last().beginWrite("edit top layer").run {
            setPixel(10, 10, 0xa0408020.toInt())
            commit().close()
        }
        val topChanged = cached.update(inputs()).snapshot.pixelAt(10, 10)
        val freshAfterTop = PixelLayerProjectionCache(256, 128, tileSize = 64)
            .update(inputs()).snapshot.pixelAt(10, 10)
        assertEquals(freshAfterTop, topChanged)

        surfaces[4].beginWrite("edit middle layer").run {
            setPixel(10, 10, 0x90902070.toInt())
            commit().close()
        }
        val middleChanged = cached.update(inputs()).snapshot.pixelAt(10, 10)
        val freshAfterMiddle = PixelLayerProjectionCache(256, 128, tileSize = 64)
            .update(inputs()).snapshot.pixelAt(10, 10)
        assertEquals(freshAfterMiddle, middleChanged)
    }

    private fun layerSurface(color: Int, x: Int, y: Int): PixelTileSurface =
        PixelTileSurface(256.coerceAtLeast(x + 1), 128.coerceAtLeast(y + 1), tileSize = 64).also { surface ->
            surface.beginWrite("layer fixture").run { setPixel(x, y, color); commit().close() }
        }
}
