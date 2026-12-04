package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class EditingCelOnlyTest {
    private val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER)
    private val cels = listOf(InkLayer(id = "c1", name = "1", parentId = "f"), InkLayer(id = "c2", name = "2", parentId = "f"))
    private val page = InkPage(layers = listOf(
        InkLayer(id = "paper", name = "Paper", role = LayerRole.BACKGROUND),
        InkLayer(id = "sketch", name = "Sketch"),
        folder.copy(animation = AnimationFolder(cels = cels.map { AnimationCel(it.id) }, current = "c1")),
    ) + cels)

    @Test fun onlyTheEditedCelAndThePaperStayShown() {
        val shown = EditingCelOnly.shown(page, "c1").layers.filter { it.visible }.map { it.id }
        assertEquals(listOf("paper", "f", "c1"), shown)
    }

    @Test fun outsideAnAnimationFolderNothingIsHidden() {
        assertSame(page, EditingCelOnly.shown(page, "sketch"))
    }
}
