package app.inkloom.engine.v5.composite

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerLineExtract
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerPropertyToggle
import app.inkloom.document.propertyEffects
import app.inkloom.document.withPropertyEffects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's Extract line as a live layer property: a filled shape shows as its outline, and the layer keeps its pixels. */
class ExtractLinePropertyTest {
    private val size = 40
    private val square = IntArray(size * size) { val x = it % size; val y = it / size; if (x in 10 until 30 && y in 10 until 30) 0xFF000000.toInt() else 0 }

    @Test fun aFilledShapeShowsAsItsOutline() {
        val shown = LayerEffectPixels.apply(square, size, size, 0, 0, PixelLayerEffects(lines = LayerLineExtract()))
        fun alpha(x: Int, y: Int) = shown[y * size + x] ushr 24
        assertTrue("the edge is drawn", (8..12).any { alpha(it, 20) > 128 })
        assertEquals("the inside is clear", 0, alpha(20, 20))
        assertEquals("outside stays clear", 0, alpha(2, 2))
    }

    @Test fun theCommandSwitchesItOnAndOffWithoutTouchingThePixels() {
        val layer = InkLayer(name = "Ink")
        val on = layer.withPropertyEffects(LayerPropertyToggle.toggled(layer.propertyEffects, LayerPropertyToggle.Kind.LINES))
        assertNotNull(on.lineExtract)
        assertTrue(on.propertyEffects.hasPixelEffects)
        assertEquals(layer.rasterTileSurface, on.rasterTileSurface)
        val off = on.withPropertyEffects(LayerPropertyToggle.toggled(on.propertyEffects, LayerPropertyToggle.Kind.LINES))
        assertNull(off.lineExtract)
        assertTrue(LayerPropertyEffects().isEmpty)
    }

    @Test fun tilesReadFarEnoughForSeamlessLines() {
        val effects = PixelLayerEffects(lines = LayerLineExtract(widthPx = 3f, noisePx = 4))
        assertTrue(effects.haloPx >= app.inkloom.engine.v5.tools.RasterLineExtraction.halo(effects.lineParameters!!))
    }
}
