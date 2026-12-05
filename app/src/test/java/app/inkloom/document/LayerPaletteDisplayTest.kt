package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerPaletteDisplayTest {
    private val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER)
    private val lower = InkLayer(id = "a", name = "A", parentId = "f", paletteColor = LayerPaletteColor.RED, paletteColorOnFolder = true)
    private val upper = InkLayer(id = "b", name = "B", parentId = "f", paletteColor = LayerPaletteColor.BLUE, paletteColorOnFolder = true)

    @Test fun aFolderShowsItsTopmostChildsColourOnlyWhenTheChildAsks() {
        assertEquals(LayerPaletteColor.BLUE, LayerPaletteDisplay.rowColor(listOf(folder, lower, upper), folder))
        val quiet = upper.copy(paletteColorOnFolder = false)
        assertEquals(LayerPaletteColor.RED, LayerPaletteDisplay.rowColor(listOf(folder, lower, quiet), folder))
        assertEquals(LayerPaletteColor.NONE, LayerPaletteDisplay.rowColor(listOf(folder, lower.copy(paletteColorOnFolder = false), quiet), folder))
    }

    @Test fun aFolderWithItsOwnColourKeepsIt() {
        val coloured = folder.copy(paletteColor = LayerPaletteColor.GREEN)
        assertEquals(LayerPaletteColor.GREEN, LayerPaletteDisplay.rowColor(listOf(coloured, lower, upper), coloured))
    }

    @Test fun theCanvasShowsTheUppermostShownLayersColour() {
        val a = lower.copy(paletteColorOnCanvas = true); val b = upper.copy(paletteColorOnCanvas = true)
        assertEquals(LayerPaletteColor.BLUE, LayerPaletteDisplay.canvasColor(listOf(folder, a, b)))
        assertEquals(LayerPaletteColor.RED, LayerPaletteDisplay.canvasColor(listOf(folder, a, b.copy(visible = false))))
        assertNull(LayerPaletteDisplay.canvasColor(listOf(folder, lower, upper)))
    }

    @Test fun theSettingsUndo() {
        val page = InkPage(layers = listOf(folder, lower, upper))
        val edit = LayerPaletteDisplayEdit("b", true, false, true, true)
        val after = requireNotNull(edit.apply(page))
        assertEquals(true, after.layers.first { it.id == "b" }.paletteColorOnCanvas)
        assertEquals(page, edit.apply(after, undo = true))
    }
}
