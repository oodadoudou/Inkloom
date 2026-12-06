package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerGenerator
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.RasterTileSurfaceRef
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** New layer > Paper goes to .clip as a paper layer and comes back as one. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipPaperLayerRoundTripTest {
    @get:Rule val temp = TemporaryFolder()

    private fun import(file: File) = ClipImporter.import(file, temp.root,
        { s -> RasterTileSurfaceRef("r", s.surfaceId, s.logicalWidth, s.logicalHeight, s.tileSize, s.revision) },
        { m -> MaskTileSurfaceRef("m", m.surfaceId, m.logicalWidth, m.logicalHeight, m.tileSize, m.revision, m.defaultAlpha, m.tileCount) },
        AndroidClipTables::open)

    @Test fun aPaperLayerStaysAPaperLayerOfItsColour() {
        val paper = InkLayer(id = "paper2", name = "Paper 2", generator = LayerGenerator.Fill(0xFF406080, paper = true), visible = false)
        val page = ClipSamplePage.page.let { it.copy(layers = it.layers.take(1) + paper + it.layers.drop(1)) }
        val file = File(temp.root, "paper.clip")
        val plan = ClipExportPlanner.plan(page, ClipSamplePage.WIDTH, ClipSamplePage.HEIGHT, page.dpi, true)
        file.outputStream().use { ClipWriter(ClipSamplePage.template, temp.root).write(plan, ClipSamplePage.source(), it) }
        val result = import(file)
        val back = result.page.layers.single { it.name == "Paper 2" }
        assertEquals(LayerGenerator.Fill(0xFF406080, paper = true), back.generator)
        assertFalse(back.visible)
        assertEquals(result.page.layers.map { it.name }, page.layers.map { it.name })
    }
}
