package app.inkloom.engine.v5.surface

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.engine.v5.composite.PixelActiveDeltaBlend
import app.inkloom.engine.v5.composite.PixelLayerProjectionCache
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeCompositePublishTest {
    private fun document(color: Int, size: Int = 64): PixelTileSurface = PixelTileSurface(size * 2, size, size).apply {
        beginWrite("base").run {
            editTile(PixelTileKey(0, 0), PixelRect(0, 0, size, size)) { pixels, _ -> pixels.fill(color) }
            commit().close()
        }
    }

    private fun ActiveStrokeDeltaTileSurface.paint(x: Int, y: Int, color: Int) {
        val size = tileSize
        editTile(PixelTileKey(x / size, y / size), PixelRect(x % size, y % size, x % size + 1, y % size + 1)) { pixels, stride ->
            pixels[(y % size) * stride + x % size] = color
        }
    }

    @Test fun multiplyLandsTheSameInPreviewSamplingAndPublication() {
        val layer = document(0xFF808080.toInt())
        val active = ActiveStrokeDeltaTileSurface(layer, "multiply", ActiveStrokeDeltaBlend.SOURCE_OVER,
            StrokeComposite(BrushBlendMode.MULTIPLY))
        active.paint(10, 10, 0xFFFF0000.toInt())
        active.paint(70, 10, 0xFFFF0000.toInt())

        val preview = PixelLayerProjectionCache(128, 64, tileSize = 64).update(listOf(PixelLayerProjectionInput(
            "paint", layer.snapshot(), activeDelta = active.previewSnapshot(),
            activeDeltaComposite = active.composite,
        ))).snapshot
        assertEquals(0xFF800000.toInt(), active.compositedPixelAt(10, 10))
        assertEquals(0xFF800000.toInt(), preview.pixelAt(10, 10))

        active.publish().close()
        assertEquals(0xFF800000.toInt(), layer.pixelAt(10, 10))
        assertEquals("Multiply over an empty tile paints the colour", 0xFFFF0000.toInt(), layer.pixelAt(70, 10))
        assertEquals(0xFF808080.toInt(), layer.pixelAt(11, 10))
    }

    @Test fun behindOnlyFillsTransparencyAndEraseRemoves() {
        val layer = PixelTileSurface(64, 64, 64).apply {
            beginWrite("half").run { setPixel(5, 5, 0xFF102030.toInt()); commit().close() }
        }
        ActiveStrokeDeltaTileSurface(layer, "behind", ActiveStrokeDeltaBlend.SOURCE_OVER, StrokeComposite(BrushBlendMode.BEHIND)).run {
            paint(5, 5, 0xFF0000FF.toInt())
            paint(6, 5, 0xFF0000FF.toInt())
            publish().close()
        }
        assertEquals(0xFF102030.toInt(), layer.pixelAt(5, 5))
        assertEquals(0xFF0000FF.toInt(), layer.pixelAt(6, 5))

        ActiveStrokeDeltaTileSurface(layer, "erase", ActiveStrokeDeltaBlend.SOURCE_OVER, StrokeComposite(BrushBlendMode.ERASE)).run {
            paint(5, 5, 0xFFFF0000.toInt())
            publish().close()
        }
        assertEquals(0, layer.pixelAt(5, 5))
    }

    @Test fun erasersIgnoreTheComposite() {
        val layer = document(0xFF808080.toInt())
        val active = ActiveStrokeDeltaTileSurface(layer, "erase", ActiveStrokeDeltaBlend.DESTINATION_OUT,
            StrokeComposite(BrushBlendMode.MULTIPLY, WatercolorEdge(4f, darkness = 1f)))
        assertEquals(StrokeComposite.NORMAL, active.composite)
        active.rollback()
    }

    @Test fun watercolorEdgeDarkensTheStrokeBorderAtPublication() {
        val layer = PixelTileSurface(128, 64, 64)
        val edge = WatercolorEdge(rangePixels = 4f, opacity = .5f, darkness = .8f)
        val active = ActiveStrokeDeltaTileSurface(layer, "wash", ActiveStrokeDeltaBlend.SOURCE_OVER, StrokeComposite(edge = edge))
        for (y in 20 until 40) for (x in 50 until 80) active.paint(x, y, 0x80408040.toInt())

        val preview = PixelLayerProjectionCache(128, 64, tileSize = 64).update(listOf(PixelLayerProjectionInput(
            "paint", layer.snapshot(), activeDelta = active.previewSnapshot(),
            activeDeltaBlend = PixelActiveDeltaBlend.SOURCE_OVER, activeDeltaComposite = active.composite,
        ))).snapshot
        active.publish().close()

        val border = layer.pixelAt(50, 30)
        val centre = layer.pixelAt(65, 30)
        assertEquals("The centre is untouched", 0x80408040.toInt(), centre)
        assertTrue("The border gains opacity", border ushr 24 > 0x80)
        assertTrue("The border darkens", (border ushr 8 and 0xff) * 255 / (border ushr 24) < 0x80 * 255 / 0x80)
        assertEquals("A tile seam inside the stroke stays interior", centre, layer.pixelAt(64, 30))
        assertEquals("Preview matches publication", border, preview.pixelAt(50, 30))
        assertEquals(0, layer.pixelAt(49, 30))
    }
}
