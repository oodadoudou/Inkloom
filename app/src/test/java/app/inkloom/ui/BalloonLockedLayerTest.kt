package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerEditingTarget
import app.inkloom.document.LayerRole
import org.junit.Assert.assertEquals
import org.junit.Test

/** A balloon drawn on a balloon layer that cannot take it is refused with a reason, not dropped. */
class BalloonLockedLayerTest {
    private val folder = InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER)
    private val balloons = InkLayer(id = "balloons", name = "Balloon", parentId = "folder")
    private val page = InkPage(layers = listOf(folder, balloons))

    @Test fun aLockedBalloonLayerOrFolderSaysWhy() {
        assertEquals(null, BalloonToolPlacement.refusal(page, "balloons"))
        assertEquals(LayerEditingTarget.Rejection.LOCKED,
            BalloonToolPlacement.refusal(page.copy(layers = listOf(folder, balloons.copy(locked = true))), "balloons"))
        assertEquals(LayerEditingTarget.Rejection.LOCKED,
            BalloonToolPlacement.refusal(page.copy(layers = listOf(folder.copy(locked = true), balloons)), "balloons"))
        assertEquals(LayerEditingTarget.Rejection.HIDDEN,
            BalloonToolPlacement.refusal(page.copy(layers = listOf(folder.copy(visible = false), balloons)), "balloons"))
    }
}
