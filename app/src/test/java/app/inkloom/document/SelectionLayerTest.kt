package app.inkloom.document

import app.inkloom.engine.v5.tools.DustMode
import app.inkloom.settings.VectorEditOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** CSP's selection layers are never output, and Remove dust keeps its settings. */
class SelectionLayerTest {
    private val page = InkPage(layers = defaultInkLayers() + InkLayer(id = "sel", name = "Selection 1", selectionLayer = true) +
        InkLayer(id = "draft", name = "Draft", draft = true))

    @Test fun selectionLayersLeaveExportsWithOrWithoutDrafts() {
        assertFalse(DraftLayerOutput.withoutDrafts(page).layers.any { it.id == "sel" })
        val withDrafts = DraftLayerOutput.asOrdinaryLayers(page)
        assertFalse(withDrafts.layers.any { it.id == "sel" })
        assertEquals(listOf(false), withDrafts.layers.filter { it.id == "draft" }.map { it.draft })
    }

    @Test fun removeDustSettingsComeBack() {
        val saved = VectorEditOptions(dustSize = 12, dustMode = DustMode.FOREGROUND).encode()
        val restored = VectorEditOptions.decode(saved)
        assertEquals(12, restored.dustSize)
        assertEquals(DustMode.FOREGROUND, restored.dustMode)
    }
}
