package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A layered PNG reopens looking as it was exported: what its pixels show is not applied again. */
class LayeredPngStackTest {
    @Test fun propertiesDrawnIntoTheLayerPngAreNotKeptToApplyAgain() {
        val layer = InkLayer(name = "Lines", lineExtract = LayerLineExtract(), borderEffect = LayerBorderEffect.Edge(2f, 0xFFFFFFFF, antiAlias = true),
            toneEffect = LayerToneEffect.STANDARD, colorReplacement = LayerColorReplacement(0xFF3080C0, 0xFFF0E0A0))
        val kept = RasterFormatService.layeredPngLayer(layer)
        assertNull(kept.lineExtract); assertNull(kept.borderEffect); assertNull(kept.toneEffect)
        assertEquals("the layer colour is not in the PNG, so it stays", layer.colorReplacement, kept.colorReplacement)
        val folder = InkLayer(name = "Folder", role = LayerRole.FOLDER, lineExtract = LayerLineExtract())
        assertEquals(folder.lineExtract, RasterFormatService.layeredPngLayer(folder).lineExtract)
    }
}
