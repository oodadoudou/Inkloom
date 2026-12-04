package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerRole
import app.inkloom.settings.ReferenceTarget
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ReferenceLayerGroupsTest {
    private val layers = listOf(
        InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER),
        InkLayer(id = "lines", name = "Lines", parentId = "folder"),
        InkLayer(id = "inner", name = "Inner", role = LayerRole.FOLDER, parentId = "folder"),
        InkLayer(id = "tone", name = "Tone", parentId = "inner"),
        InkLayer(id = "colour", name = "Colour"),
    )

    @After fun clear() { ReferenceLayerGroups.selected = emptySet() }

    @Test
    fun layerInFolderRefersToEverythingInTheEditingLayersFolderAndNothingOutside() {
        val ids = ReferenceLayerGroups.ids(ReferenceTarget.FOLDER_LAYERS, emptySet(), "lines", layers)
        assertEquals(setOf("lines", "inner", "tone"), ids)
        // Outside any folder: only the editing layer, as CSP says.
        assertEquals(setOf("colour"), ReferenceLayerGroups.ids(ReferenceTarget.FOLDER_LAYERS, emptySet(), "colour", layers))
    }

    @Test
    fun selectedLayerRefersToThePalettesSelectionWithTheEditingLayer() {
        ReferenceLayerGroups.selected = setOf("tone")
        assertEquals(setOf("tone", "colour"), ReferenceLayerGroups.ids(ReferenceTarget.SELECTED_LAYERS, emptySet(), "colour", layers))
        assertEquals(setOf("lines"), ReferenceLayerGroups.ids(ReferenceTarget.REFERENCE_LAYERS, setOf("lines"), "colour", layers))
    }
}
