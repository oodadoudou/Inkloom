package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** PSD records as Inkloom layers; CSP's exported correction layers come back as adjustments. */
class PsdLayerImportTest {
    private val curves = LayerAdjustment(kind = LayerAdjustmentKind.CURVES,
        greenCurve = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(.25f, .15f), AdjustmentCurvePoint(1f, 1f)))

    @Test fun adjustmentRecordsBecomeAdjustmentLayers() {
        val source = PsdRasterCodec.Layer("色調曲線 1", visible = false, clipped = true, opacity = 128, colorLabel = 4, adjustment = curves)
        assertFalse(PsdLayerImport.hasPixels(source, folder = false))
        val layer = PsdLayerImport.layer(source, folder = false, parentId = "group", raster = null, mask = null)
        assertEquals(LayerRole.ADJUSTMENT, layer.role); assertEquals(curves, layer.adjustment); assertNull(layer.rasterTileSurface)
        assertEquals("group", layer.parentId); assertFalse(layer.visible); assertTrue(layer.clippedToBelow)
        assertEquals(128 / 255f, layer.opacity); assertEquals(LayerPaletteColor.GREEN, layer.paletteColor)
    }

    @Test fun rasterAndFolderRecordsKeepTheirRoles() {
        val raster = PsdRasterCodec.Layer("圖層 1", locked = true, alphaLock = true)
        assertTrue(PsdLayerImport.hasPixels(raster, folder = false))
        PsdLayerImport.layer(raster, false, null, null, null).let { assertEquals(LayerRole.CUSTOM, it.role); assertNull(it.adjustment); assertTrue(it.locked && it.alphaLock) }
        val folder = PsdRasterCodec.Layer("資料夾", section = 2, blend = "pass", alphaLock = true)
        assertFalse(PsdLayerImport.hasPixels(folder, folder = true))
        PsdLayerImport.layer(folder, true, null, null, null).let { assertEquals(LayerRole.FOLDER, it.role); assertTrue(it.collapsed && it.passThrough); assertFalse(it.alphaLock) }
    }
}
