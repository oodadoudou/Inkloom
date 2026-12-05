package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class BalloonTypedIntoLockTest {
    @Test fun textTypedIntoABalloonInALockedFolderStaysPlainText() {
        val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER, locked = true)
        val layer = InkLayer(id = "b", name = "Balloon", parentId = "f")
        val empty = PageElement.Balloon(id = "bal", x = .1f, y = .1f, width = 400f, height = 300f, layerId = "b")
        val page = InkPage(width = 1000f, height = 1000f, layers = defaultInkLayers() + folder + layer, elements = listOf(empty))
        val typed = PageElement.Text(x = .2f, y = .2f, text = "Hi")
        assertEquals(listOf(typed), BalloonLinks.typedInto(page, typed))
    }
}
