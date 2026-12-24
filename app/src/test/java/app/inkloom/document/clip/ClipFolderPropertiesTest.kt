package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerLineExtract
import app.inkloom.document.LayerRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A folder's own Extract line reaches .clip as pixels, since .clip has no such folder property. */
class ClipFolderPropertiesTest {
    private fun page(folder: InkLayer) = InkPage(width = 100f, height = 100f, layers = listOf(
        InkLayer(id = "bg", name = "Paper", role = LayerRole.BACKGROUND),
        InkLayer(id = "child", name = "Child", parentId = folder.id), folder))

    @Test fun aFolderWithExtractLineIsWrittenAsOneLayerOfWhatItShows() {
        val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER, lineExtract = LayerLineExtract())
        val plan = ClipExportPlanner.plan(page(folder), 100, 100, 72f, true).layers.single()
        assertEquals(false, plan.folder)
        assertTrue(plan.children.isEmpty())
    }

    /** .clip's own edge is always outside: another one is written as the pixels it shows. */
    @Test fun aFolderWithAnInsideEdgeIsWrittenAsWhatItShows() {
        val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER, borderEffect = LayerBorderEffect.Edge(2f, 0xFFFFFFFF, antiAlias = true,
            placement = app.inkloom.engine.v5.selection.SelectionStrokePlacement.INSIDE))
        val plan = ClipExportPlanner.plan(page(folder), 100, 100, 72f, true).layers.single()
        assertEquals(false, plan.folder)
        assertEquals(null, plan.effects)
    }

    @Test fun aFolderWithOnlyAnEdgeStaysAFolderWithTheEdgeAsALayerProperty() {
        val folder = InkLayer(id = "f", name = "Folder", role = LayerRole.FOLDER, borderEffect = LayerBorderEffect.Edge(2f, 0xFFFFFFFF, antiAlias = true))
        val plan = ClipExportPlanner.plan(page(folder), 100, 100, 72f, true).layers.single()
        assertTrue(plan.folder && plan.effects != null)
        assertEquals(listOf("child"), plan.children.map { it.source.id })
    }
}
