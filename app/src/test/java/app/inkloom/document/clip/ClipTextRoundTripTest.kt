package app.inkloom.document.clip

import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.PageElement
import app.inkloom.document.RasterTileSurfaceRef
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Inkloom text written as .clip text layers and read back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipTextRoundTripTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun textLayersReadBackAsTheSameText() {
        val file = File(temp.root, "text.clip")
        ClipSamplePage.writeText(ClipSamplePage.template, temp.root, file)
        val result = ClipImporter.import(file, temp.root, { s -> RasterTileSurfaceRef("r", s.surfaceId, s.logicalWidth, s.logicalHeight, s.tileSize, s.revision) },
            { m -> MaskTileSurfaceRef("m", m.surfaceId, m.logicalWidth, m.logicalHeight, m.tileSize, m.revision, m.defaultAlpha, m.tileCount) },
            AndroidClipTables::open)
        val texts = result.page.elements.filterIsInstance<PageElement.Text>()
        assertEquals(result.notes.toString(), 2, texts.size)
        ClipSamplePage.texts.take(2).forEach { written ->
            val read = texts.single { it.text == written.text }
            val layer = result.page.layers.single { it.id == read.layerId }
            assertEquals(ClipSamplePage.textPage.layers.single { it.id == written.layerId }.name, layer.name)
            assertEquals(written.textSize, read.textSize, .05f)
            assertEquals(written.colorArgb, read.colorArgb)
            assertEquals(written.vertical, read.vertical); assertEquals(written.bold, read.bold); assertEquals(written.italic, read.italic)
            assertEquals(written.underline, read.underline); assertEquals(written.alignment, read.alignment)
            assertEquals(written.lineSpacing, read.lineSpacing, 1e-3f)
            assertEquals(written.horizontalRatio, read.horizontalRatio, 1e-5f); assertEquals(written.verticalRatio, read.verticalRatio, 1e-5f)
            assertEquals(written.backgroundArgb, read.backgroundArgb)
            assertEquals(written.x * ClipSamplePage.WIDTH, read.x * ClipSamplePage.WIDTH, 1f)
            assertEquals(written.y * ClipSamplePage.HEIGHT, read.y * ClipSamplePage.HEIGHT, 1f)
        }
        // The spaced text has no .clip equivalent: its layer was written as pixels, not as a text layer.
        val spaced = result.page.layers.single { it.name == "文字 spaced" }
        assertTrue(result.page.elements.none { it.layerId == spaced.id })
    }
}
