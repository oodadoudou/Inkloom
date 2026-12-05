package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageElementHitTestTest {
    @Test fun theImageDrawnOnTopIsPicked() {
        // A folder at the top whose layer sits low in the list (grouped from below another layer).
        val layers = defaultInkLayers() + InkLayer(id = "inFolder", name = "In folder", parentId = "folder") +
            InkLayer(id = "middle", name = "Middle") + InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER)
        fun image(id: String, layer: String) = PageElement.Image(id = id, layerId = layer, x = .1f, y = .1f, width = 400f, height = 400f, assetPath = "/tmp/$id")
        val page = InkPage(width = 1000f, height = 1000f, layers = layers, elements = listOf(image("under", "middle"), image("over", "inFolder")))
        assertEquals("over", ImageElementHitTest.find(page, .3f, .3f)?.id)
    }
}
