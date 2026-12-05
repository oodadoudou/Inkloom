package app.inkloom.document

import app.inkloom.ui.CelMotionKeys
import org.junit.Assert.assertEquals
import org.junit.Test

class CelKeyCheckVisibleTest {
    @Test fun onlyCheckVisibleLayersSkipsHiddenCels() {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = listOf(AnimationCel("a"), AnimationCel("b"), AnimationCel("c")), current = "a"))
        val page = InkPage(layers = listOf(folder,
            InkLayer(id = "a", name = "A", parentId = "f"),
            // A cel folder with every drawing inside hidden, and a cel at no opacity.
            InkLayer(id = "b", name = "B", parentId = "f", role = LayerRole.FOLDER, visible = false),
            InkLayer(id = "b1", name = "B1", parentId = "b", visible = false),
            InkLayer(id = "c", name = "C", parentId = "f", visible = false, opacity = 0f)))
        assertEquals(listOf("a", "b", "c"), CelMotionKeys.cels(page, "f", onlyVisible = false))
        assertEquals(listOf("a"), CelMotionKeys.cels(page, "f", onlyVisible = true))
    }
}
