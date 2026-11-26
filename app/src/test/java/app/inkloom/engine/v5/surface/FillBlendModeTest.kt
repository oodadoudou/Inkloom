package app.inkloom.engine.v5.surface

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.ui.RasterGradientPaint
import org.junit.Assert.assertEquals
import org.junit.Test

class FillBlendModeTest {
    @Test fun fillCompositesWithItsBlendingModeAndUnderpaintsNothing() {
        val pixels = PixelTileSurface(64, 64, 64)
        pixels.beginWrite("gray").use { write -> write.setPixel(10, 10, 0xFF808080.toInt()); write.commit().close() }
        val mask = MaskTileSurface(64, 64, 64)
        mask.beginWrite("region").use { it.setAlpha(10, 10, 255); it.setAlpha(11, 10, 255); it.commit().close() }

        val edit = requireNotNull(RasterSelectionContent.fill(pixels, mask.snapshot(), 0xFFFF0000.toInt(), 1f,
            edgeUnderpaintPixels = 2, blendMode = BrushBlendMode.MULTIPLY))

        assertEquals(0xFF800000.toInt(), pixels.pixelAt(10, 10))
        assertEquals(0xFFFF0000.toInt(), pixels.pixelAt(11, 10))
        assertEquals("No underpaint fringe with a blending mode", 0, pixels.pixelAt(12, 10))
        edit.record.close()
    }

    @Test fun alphaLockedFillKeepsLayerCoverage() {
        val pixels = PixelTileSurface(64, 64, 64)
        pixels.beginWrite("half").use { write -> write.setPixel(10, 10, 0x80404040.toInt()); write.commit().close() }
        val mask = MaskTileSurface(64, 64, 64)
        mask.beginWrite("region").use { it.setAlpha(10, 10, 255); it.setAlpha(11, 10, 255); it.commit().close() }

        RasterSelectionContent.fill(pixels, mask.snapshot(), 0xFF000000.toInt(), 1f, preserveAlpha = true,
            blendMode = BrushBlendMode.SCREEN)?.record?.close()

        assertEquals(0x80404040.toInt(), pixels.pixelAt(10, 10))
        assertEquals(0, pixels.pixelAt(11, 10))
    }

    @Test fun gradientColoursArePremultipliedByCoverage() {
        assertEquals(0xFFFF0000.toInt(), RasterGradientPaint.premultiplied(0xFFFF0000.toInt(), 255))
        assertEquals(0x80800000.toInt(), RasterGradientPaint.premultiplied(0xFFFF0000.toInt(), 128))
        assertEquals(0, RasterGradientPaint.premultiplied(0x00FF0000, 255))
    }
}
