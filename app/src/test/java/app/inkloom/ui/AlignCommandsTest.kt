package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageElement
import app.inkloom.document.AlignReference
import app.inkloom.settings.AlignTarget
import app.inkloom.settings.AppSettings
import app.inkloom.settings.alignPalette
import app.inkloom.settings.withAlignPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Edit > Align/Distribute run as commands moves the objects as the palette's buttons do. */
class AlignCommandsTest {
    @Test
    fun alignLeftFromTheEditMenuPutsTheEditingLayersObjectsOnTheCanvasEdge() {
        var settings = AppSettings().withAlignPalette { it.copy(target = AlignTarget.OBJECTS, reference = AlignReference.CANVAS) }
        val page = InkPage(width = 1000f, height = 1000f, elements = listOf(
            PageElement.Shape(id = "a", x = .2f, y = .1f, width = 30f, height = 30f, layerId = "ink"),
            PageElement.Shape(id = "b", x = .6f, y = .5f, width = 80f, height = 30f, layerId = "ink"),
        ))
        var moved = emptyList<PageElement>()
        val registry = CommandRegistry(alignCommands(AlignCommandHandlers({ settings }, { settings = it },
            { AlignDistributeHost(page, null, emptySet(), listOf("ink")) { moved = it } }, File("."))))

        assertTrue(registry.run("edit.align.align_left"))
        assertEquals(listOf(0f, 0f), moved.map { it.x })

        registry.run("edit.align.to.selection")
        assertEquals(AlignReference.SELECTION, settings.alignPalette.reference)
        assertTrue(registry["edit.align.to.selection"]!!.selected())
    }
}
