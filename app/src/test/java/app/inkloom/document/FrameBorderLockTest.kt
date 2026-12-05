package app.inkloom.document

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameBorderLockTest {
    private val folder = InkLayer(id = "f", name = "Frame", role = LayerRole.FOLDER, frame = FrameBorder(listOf(FrameGeometry.rectangle(.1f, .1f, .9f, .9f))))

    @Test fun framesOfALockedOrHiddenFolderDoNotChange() {
        assertTrue(FrameBorderEdits.editable(InkPage(layers = listOf(folder)), folder))
        val locked = folder.copy(locked = true)
        assertFalse(FrameBorderEdits.editable(InkPage(layers = listOf(locked)), locked))
        val hidden = folder.copy(visible = false)
        assertFalse(FrameBorderEdits.editable(InkPage(layers = listOf(hidden)), hidden))
        // Inside a locked folder.
        val outer = InkLayer(id = "o", name = "Outer", role = LayerRole.FOLDER, locked = true)
        val inner = folder.copy(parentId = "o")
        assertFalse(FrameBorderEdits.editable(InkPage(layers = listOf(outer, inner)), inner))
    }
}
