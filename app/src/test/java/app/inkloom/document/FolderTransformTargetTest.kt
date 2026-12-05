package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderTransformTargetTest {
    private val outer = InkLayer(id = "outer", name = "Outer", role = LayerRole.FOLDER)
    private val folder = InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER, parentId = outer.id)
    private val inside = InkLayer(id = "inside", name = "Inside", parentId = folder.id)
    private val layers = defaultInkLayers() + outer + folder + inside

    @Test fun aSelectedFolderCanBeTransformedUnlessLockedOrHidden() {
        assertNull(LayerEditingTarget.transformRejection(layers, folder.id))
        assertNull(LayerEditingTarget.transformRejection(layers, inside.id))
        assertEquals(LayerEditingTarget.Rejection.LOCKED,
            LayerEditingTarget.transformRejection(layers.map { if (it.id == outer.id) it.copy(locked = true) else it }, folder.id))
        assertEquals(LayerEditingTarget.Rejection.HIDDEN,
            LayerEditingTarget.transformRejection(layers.map { if (it.id == outer.id) it.copy(visible = false) else it }, folder.id))
        assertEquals(LayerEditingTarget.Rejection.BACKGROUND, LayerEditingTarget.transformRejection(layers, LayerIds.BACKGROUND))
    }
}
