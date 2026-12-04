package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CelThumbnailsTest {
    @Test fun `a folder cel's thumbnail takes everything inside it, shown`() {
        val layers = listOf(
            InkLayer(id = "anim", name = "Animation", role = LayerRole.FOLDER),
            InkLayer(id = "cel", name = "1", role = LayerRole.FOLDER, parentId = "anim", visible = false),
            InkLayer(id = "line", name = "Line", parentId = "cel"),
            InkLayer(id = "deep", name = "Deep", role = LayerRole.FOLDER, parentId = "cel"),
            InkLayer(id = "colour", name = "Colour", parentId = "deep"),
            InkLayer(id = "other", name = "2", parentId = "anim"),
        )
        val inside = CelThumbnails.layersOf(layers, "cel")
        assertEquals(listOf("cel", "line", "deep", "colour"), inside.map { it.id })
        val cel = inside.first()
        assertNull(cel.parentId); assertTrue(cel.visible)
    }
}
