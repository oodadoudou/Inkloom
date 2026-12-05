package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerBulkEditsTest {
    private val surface = RasterTileSurfaceRef("/tmp/m", "s", 10, 10, 128, 1)

    private fun page(vararg layers: InkLayer, elements: List<PageElement> = emptyList()) =
        InkPage(layers = defaultInkLayers() + layers, elements = elements)

    @Test fun emptyLayersAreThoseWithNothingInThem() {
        val p = page(
            InkLayer(id = "blank", name = "Blank"),
            InkLayer(id = "erased", name = "Erased", rasterTileSurface = surface),
            InkLayer(id = "drawn", name = "Drawn", rasterTileSurface = surface),
            InkLayer(id = "unloaded", name = "Unloaded", rasterTileSurface = surface),
            InkLayer(id = "tone", name = "Tone", generator = LayerGenerator.Tone()),
            InkLayer(id = "vector", name = "Vector", vector = VectorLayerContent()),
            InkLayer(id = "ruled", name = "Ruled", rulers = LayerRulers(perspective = PerspectiveRuler.create(1))),
            InkLayer(id = "text", name = "Text"),
            InkLayer(id = "locked", name = "Locked", locked = true),
            InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER),
            InkLayer(id = "full", name = "Full", role = LayerRole.FOLDER),
            InkLayer(id = "child", name = "Child", parentId = "full", rasterTileSurface = surface),
            InkLayer(id = "adjust", name = "Adjust", role = LayerRole.ADJUSTMENT),
            elements = listOf(PageElement.Text(x = 0f, y = 0f, text = "hi", layerId = "text")),
        )
        val tiles = mapOf("erased" to 0, "drawn" to 3, "child" to 1)
        // An empty Layer 1 goes too, as in CSP.
        assertEquals(setOf(LayerIds.INK, "blank", "erased", "vector", "folder"), LayerBulkEdits.emptyLayerIds(p) { tiles[it] })
    }

    @Test fun hiddenLayersSkipLockedAndProtectedOnes() {
        val p = page(
            InkLayer(id = "a", name = "A", visible = false),
            InkLayer(id = "b", name = "B"),
            InkLayer(id = "c", name = "C", visible = false, locked = true),
            InkLayer(id = "f", name = "F", role = LayerRole.FOLDER, visible = false),
            InkLayer(id = "fc", name = "FC", parentId = "f"),
            InkLayer(id = "g", name = "G", role = LayerRole.FOLDER, visible = false),
            InkLayer(id = "gc", name = "GC", parentId = "g", locked = true),
        )
        assertEquals(setOf("a", "f"), LayerBulkEdits.hiddenLayerIds(p))
        assertEquals("the paper is never deleted; Layer 1 is, as in CSP", setOf(LayerIds.INK),
            LayerBulkEdits.hiddenLayerIds(InkPage(layers = defaultInkLayers().map { it.copy(visible = false) } +
                InkLayer(id = ComicPageNumbers.LAYER_ID, name = "Page number", role = LayerRole.INK, visible = false))))
    }

    @Test fun deletingTheSelectionIsOneLayerTreeStep() {
        val p = page(InkLayer(id = "a", name = "A", visible = false), InkLayer(id = "f", name = "F", role = LayerRole.FOLDER, visible = false),
            InkLayer(id = "fc", name = "FC", parentId = "f"), InkLayer(id = "keep", name = "Keep"))
        val ids = LayerBulkEdits.hiddenLayerIds(p)
        val edit = LayerTreeEdit.create(p, LayerTreeAction.DELETE, ids.first(), ids)
        assertEquals(defaultInkLayers().map { it.id } + "keep", edit.afterLayers.map { it.id })
        val after = edit.apply(p, undo = false)!!
        assertEquals(p.layers, edit.apply(after, undo = true)!!.layers)
    }

    @Test fun hideDraftsHidesOnlyVisibleDraftsAndUndoes() {
        val p = page(InkLayer(id = "d1", name = "D1", draft = true), InkLayer(id = "d2", name = "D2", draft = true, visible = false),
            InkLayer(id = "n", name = "N"), InkLayer(id = "d3", name = "D3", draft = true, locked = true))
        val edit = LayerBulkEdits.hideDrafts(p)!!
        val after = edit.apply(p, undo = false)!!
        assertEquals(listOf("d2", "d1", "d3").sorted(), after.layers.filter { !it.visible }.map { it.id }.sorted())
        assertEquals(true, after.layers.first { it.id == "n" }.visible)
        assertEquals(p, edit.apply(after, undo = true))
        assertNull(LayerBulkEdits.hideDrafts(after))
    }
}
