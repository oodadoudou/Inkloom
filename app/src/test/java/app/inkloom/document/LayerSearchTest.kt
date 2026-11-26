package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerSearchTest {
    private val layers = defaultInkLayers() + listOf(
        InkLayer(id = "sketch", name = "Rough sketch", draft = true, paletteColor = LayerPaletteColor.BLUE),
        InkLayer(id = "chars", name = "Characters", role = LayerRole.FOLDER),
        InkLayer(id = "lines", name = "Line art", parentId = "chars", vector = VectorLayerContent(), locked = true),
        InkLayer(id = "flat", name = "Flats", parentId = "chars", clippedToBelow = true, mask = LayerMask(), paletteColor = LayerPaletteColor.RED),
        InkLayer(id = "tone", name = "Tone 1", generator = LayerGenerator.Tone(), visible = false),
        InkLayer(id = "curve", name = "Curves", role = LayerRole.ADJUSTMENT, reference = true),
    )
    private val order = LayerHierarchy.panelOrder(layers)

    private fun ids(search: LayerSearch) = search.rows(layers, order).map { it.id }

    @Test fun nameMatchesIgnoringCaseAndKeepsTheFolder() {
        assertEquals(listOf("chars", "lines"), ids(LayerSearch(query = " LINE ")))
        assertEquals(order.map { it.id }, ids(LayerSearch()))
    }

    @Test fun kindsMatchAnyChosen() {
        assertEquals(listOf("tone"), ids(LayerSearch(kinds = setOf(LayerSearchKind.GENERATED))))
        assertEquals(listOf("curve", "chars", "lines"), ids(LayerSearch(kinds = setOf(LayerSearchKind.VECTOR, LayerSearchKind.ADJUSTMENT))))
        assertEquals(LayerSearchKind.RASTER, LayerSearch.kindOf(layers.first { it.id == LayerIds.INK }))
    }

    @Test fun statusesMustAllHoldButVisibilityIsEither() {
        assertEquals(listOf("chars", "flat"), ids(LayerSearch(statuses = setOf(LayerSearchStatus.CLIPPED, LayerSearchStatus.MASK))))
        assertEquals(emptyList<String>(), ids(LayerSearch(statuses = setOf(LayerSearchStatus.CLIPPED, LayerSearchStatus.DRAFT))))
        assertEquals(listOf("tone"), ids(LayerSearch(statuses = setOf(LayerSearchStatus.HIDDEN))))
        assertEquals(order.map { it.id }, ids(LayerSearch(statuses = setOf(LayerSearchStatus.HIDDEN, LayerSearchStatus.VISIBLE))))
        // The background is locked in its own right; Line art is locked too.
        assertTrue("lines" in ids(LayerSearch(statuses = setOf(LayerSearchStatus.LOCKED))))
        assertEquals(listOf("curve"), ids(LayerSearch(statuses = setOf(LayerSearchStatus.REFERENCE))))
        assertEquals(listOf("sketch"), ids(LayerSearch(statuses = setOf(LayerSearchStatus.DRAFT))))
    }

    @Test fun coloursCombineWithTheNameAndToggle() {
        val search = LayerSearch().toggled(LayerPaletteColor.RED).toggled(LayerPaletteColor.BLUE)
        assertEquals(listOf("chars", "flat", "sketch"), ids(search))
        assertEquals(listOf("sketch"), ids(search.copy(query = "rough")))
        assertFalse(search.toggled(LayerPaletteColor.RED).toggled(LayerPaletteColor.BLUE).isActive)
        val filtered = search.toggled(LayerSearchKind.FOLDER).toggled(LayerSearchStatus.LOCKED).copy(query = "x")
        assertTrue(filtered.hasFilters)
        assertEquals(LayerSearch(query = "x"), filtered.cleared())
    }
}
