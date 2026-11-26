package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerColorReplacement
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.*
import org.junit.Test

class PixelLayerEffectProjectionTest {
    private val black = 0xFF000000.toInt()
    private val red = 0xFFFF0000.toInt()
    private val edge = PixelLayerEffects(border = LayerBorderEffect.Edge(4f, 0xFFFF0000))

    private fun surface(format: PixelTileFormat = PixelTileFormat.PREMULTIPLIED_SRGB_8888, fill: (Int, Int) -> Int?) =
        PixelTileSurface(128, 64, tileSize = 64, pixelFormat = format).also { surface ->
            surface.beginWrite("fixture").run {
                for (y in 0 until 64) for (x in 0 until 128) fill(x, y)?.let { setPixel(x, y, it) }
                commit().close()
            }
        }

    /** An opaque block ending just left of the tile seam at x = 64. */
    private fun block() = surface { x, y -> if (x in 50 until 62 && y in 20 until 40) 0xFF00FF00.toInt() else null }

    @Test fun edgeReachesIntoTilesWithoutSourcePixelsAndNeverEditsTheLayer() {
        val ink = block()
        assertEquals(setOf(PixelTileKey(0, 0)), ink.snapshot().tileKeys)
        val cache = PixelGroupProjectionCache(128, 64, tileSize = 64)
        val result = cache.update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot(), effects = edge)))).snapshot
        assertEquals(red, result.pixelAt(65, 30))
        assertEquals(red, result.pixelAt(46, 30))
        assertEquals(0xFF00FF00.toInt(), result.pixelAt(55, 30))
        assertEquals(0, result.pixelAt(70, 30))
        assertEquals(0, ink.pixelAt(65, 30))
        assertEquals(0, cache.update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot(), effects = edge)))).recomposedTileCount)
        val plain = cache.update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot())))).snapshot
        assertEquals(0, plain.pixelAt(65, 30))
    }

    @Test fun liveStrokeAndLayerColorPassThroughTheEffect() {
        val ink = surface { _, _ -> null }
        val stroke = surface { x, y -> if (x in 10 until 20 && y in 10 until 20) black else null }
        val gray = PixelLayerEffects(expression = LayerExpressionColor(LayerExpressionMode.GRAY))
        val input = PixelLayerProjectionInput("ink", ink.snapshot(), activeDelta = stroke.snapshot(),
            colorReplacement = LayerColorReplacement(0xFFFF0000, 0xFFFFFFFF), effects = gray)
        val result = PixelGroupProjectionCache(128, 64, tileSize = 64).update(listOf(PixelProjectionNode.Paint(input))).snapshot
        val pixel = result.pixelAt(15, 15)
        assertEquals(255, pixel ushr 24)
        assertEquals(54, pixel and 255)
        assertEquals(pixel ushr 16 and 255, pixel and 255)
    }

    @Test fun incrementalUpdateRecomputesOnlyTilesNearTheChange() {
        val ink = PixelTileSurface(256, 64, tileSize = 64)
        val cache = PixelLayerEffectCache(256, 64, tileSize = 64)
        ink.beginWrite("dot").run { setPixel(10, 10, black); setPixel(240, 10, black); commit().close() }
        val first = cache.update(PixelLayerProjectionInput("ink", ink.snapshot()), edge)
        val farTile = first.tileInfo.single { it.key == PixelTileKey(3, 0) }.generation
        ink.beginWrite("more").run { setPixel(12, 12, black); commit().close() }
        val second = cache.update(PixelLayerProjectionInput("ink", ink.snapshot()), edge)
        assertEquals(farTile, second.tileInfo.single { it.key == PixelTileKey(3, 0) }.generation)
        assertEquals(red, second.pixelAt(15, 12))
        ink.beginWrite("erase").run { setPixel(10, 10, 0); setPixel(12, 12, 0); commit().close() }
        val third = cache.update(PixelLayerProjectionInput("ink", ink.snapshot()), edge)
        assertEquals(setOf(PixelTileKey(3, 0)), third.tileKeys)
    }

    @Test fun groupEffectsApplyOnceToTheIsolatedFolderResult() {
        val left = surface { x, y -> if (x in 10 until 20 && y in 10 until 20) black else null }
        val right = surface { x, y -> if (x in 30 until 40 && y in 10 until 20) black else null }
        val children = listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("left", left.snapshot())),
            PixelProjectionNode.Paint(PixelLayerProjectionInput("right", right.snapshot())))
        val result = PixelGroupProjectionCache(128, 64, tileSize = 64)
            .update(listOf(PixelProjectionNode.Group("folder", children, effects = edge))).snapshot
        assertEquals(red, result.pixelAt(22, 15))
        assertEquals(red, result.pixelAt(15, 7))
        assertEquals(black, result.pixelAt(15, 15))
        val through = PixelGroupProjectionCache(128, 64, tileSize = 64)
            .update(listOf(PixelProjectionNode.Group("folder", children, passThrough = true, effects = edge))).snapshot
        assertEquals(0, through.pixelAt(22, 15))
    }

    @Test fun clippedFolderIsLimitedToTheLayerBelow() {
        val base = surface { x, y -> if (x < 32 && y < 32) black else null }
        val shade = surface { x, y -> if (y < 32) red else null }
        val nodes = listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("base", base.snapshot())),
            PixelProjectionNode.Group("shading", listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("shade", shade.snapshot()))),
                clipToBaseBelow = true))
        val result = PixelGroupProjectionCache(128, 64, tileSize = 64).update(nodes).snapshot
        assertEquals(red, result.pixelAt(10, 10))
        assertEquals(0, result.pixelAt(80, 10))
        val hidden = PixelGroupProjectionCache(128, 64, tileSize = 64).update(nodes.mapIndexed { index, node ->
            if (index == 1) (node as PixelProjectionNode.Group).copy(visible = false) else node } +
            PixelProjectionNode.Paint(PixelLayerProjectionInput("above", shade.snapshot(), clipToBaseBelow = true))).snapshot
        assertEquals("a hidden clipped folder does not become a clipping base", red, hidden.pixelAt(10, 10))
        assertEquals(0, hidden.pixelAt(80, 10))
    }

    @Test fun f16LayersReceiveTheSameEffects() {
        val f16 = PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16
        val ink = PixelTileSurface(128, 64, tileSize = 64, pixelFormat = f16)
        ink.beginWrite("dot").run {
            for (y in 20 until 30) for (x in 20 until 30) setLinearPixel(x, y, app.inkloom.engine.v5.surface.LinearRgba(0f, 0f, 0f, 1f))
            commit().close()
        }
        val result = PixelGroupProjectionCache(128, 64, tileSize = 64, format = f16)
            .update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput("ink", ink.snapshot(), effects = edge))))
            .snapshot.linearPixelAt(17, 25)
        assertEquals(1f, result.alpha, .01f)
        assertEquals(1f, result.red, .01f)
        assertEquals(0f, result.green, .01f)
    }
}
