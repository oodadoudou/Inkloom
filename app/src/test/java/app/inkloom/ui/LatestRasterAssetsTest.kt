package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.RasterTileSurfaceRef
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestRasterAssetsTest {
    private fun ref(name: String) = RasterTileSurfaceRef(name, "s", 1600, 1600, 128, 1)
    private fun layers(name: String?) = listOf(InkLayer(id = "ink", name = "Layer 1", rasterTileSurface = name?.let(::ref)))

    @Test
    fun aPageComposedForAnEarlierSaveDoesNotReplaceALaterOne() {
        val latest = LatestRasterAssets(layers("a"))
        latest.saved("ink", ref("b") to 0)
        // Another layer changed while the first save is not composed yet.
        latest.composed(layers("a"))
        assertEquals(ref("b") to 0, latest["ink"])
        latest.saved("ink", ref("c") to 0)
        latest.composed(layers("b"))
        assertEquals(ref("c") to 0, latest["ink"])
        latest.composed(layers("c"))
        assertEquals(ref("c") to 0, latest["ink"])
    }

    @Test
    fun aChangeMadeElsewhereIsTakenOver() {
        val latest = LatestRasterAssets(layers("a"))
        latest.saved("ink", ref("b") to 0)
        latest.composed(layers("b"))
        // A filter undone, a cleared layer: the document's pixels are not a save of this canvas.
        latest.composed(layers("filtered"))
        assertEquals(ref("filtered") to 0, latest["ink"])
        latest.composed(layers(null))
        assertEquals(null to 0, latest["ink"])
        latest.replaced("ink", ref("grown") to 1)
        latest.composed(layers(null))
        assertEquals(ref("grown") to 1, latest["ink"])
    }
}
