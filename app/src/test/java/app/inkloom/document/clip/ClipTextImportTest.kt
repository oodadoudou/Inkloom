package app.inkloom.document.clip

import app.inkloom.document.InkTextAlignment
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.PageElement
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CSP PRO 1.5 text layers (1000 × 1000 px, 350 dpi, Iwata Antic Std B 30 pt, colour #052321):
 * - sample_text_horizontal: "Hello" / "中文 ab", horizontal, bold, underlined, centred;
 * - sample_text_vertical_set: "あ12ABCい", vertical, horizontal ratio 60 %, vertical 109 %, line space
 *   117.4 %, character spacing 0.8, black background at 25 %.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipTextImportTest {
    @get:Rule val temp = TemporaryFolder()
    private val rasters = mutableMapOf<String, PixelTileSurface>()
    private fun saveRaster(surface: PixelTileSurface) = RasterTileSurfaceRef("mem/${rasters.size}", surface.surfaceId, surface.logicalWidth,
        surface.logicalHeight, surface.tileSize, surface.revision).also { rasters[it.manifestAssetPath] = surface }
    private fun saveMask(mask: MaskTileSurfaceSnapshot) = MaskTileSurfaceRef("mask/x", mask.surfaceId, mask.logicalWidth,
        mask.logicalHeight, mask.tileSize, mask.revision, mask.defaultAlpha, mask.tileCount)

    private fun fixture(name: String) = File(temp.root, name).apply {
        writeBytes(requireNotNull(ClipTextImportTest::class.java.getResourceAsStream("/clip/$name")) { "fixture $name missing" }.use { it.readBytes() })
    }
    private fun read(name: String) = ClipImporter.import(fixture(name), temp.root, ::saveRaster, ::saveMask, AndroidClipTables::open)

    @Test fun horizontalTextImportsAsEditableText() {
        val result = read("sample_text_horizontal.clip")
        val page = result.page
        val layer = page.layers.single { it.name == "Hello 中文 ab" }
        assertNull(result.notes.toString(), layer.rasterTileSurface)
        val text = page.elements.single() as PageElement.Text
        assertEquals(layer.id, text.layerId)
        assertEquals("Hello\n中文 ab", text.text)
        assertEquals(30f * 350f / 72f, text.textSize, .01f)
        assertEquals(0xFF052321L, text.colorArgb)
        assertFalse(text.vertical); assertTrue(text.bold); assertFalse(text.italic); assertTrue(text.underline)
        assertEquals(InkTextAlignment.CENTER, text.alignment)
        assertEquals(1.25f, text.lineSpacing, 1e-4f)
        assertEquals(1f, text.horizontalRatio); assertNull(text.backgroundArgb)
        assertEquals("Iwata Antic Std B", text.sourceFont?.family)
        // CSP's frame: x -123…372, y 194…522 px.
        assertEquals(-123f / 1000f, text.x, 1e-5f); assertEquals(194f / 1000f, text.y, 1e-5f); assertEquals(495f, text.width, .01f)
        assertTrue(text.height >= 328f)
    }

    /** sample_text_circular: "ABCDEF" made with CSP's Circular text sub tool (radius 100, clockwise). */
    @Test fun circularTextKeepsItsImageInsteadOfReadingAsStraightText() {
        val result = read("sample_text_circular.clip")
        assertTrue("no straight text in its place", result.page.elements.isEmpty())
        val layer = result.page.layers.single { it.name == "ABCDEF" }
        val pixels = rasters.getValue(requireNotNull(layer.rasterTileSurface).manifestAssetPath).snapshot()
        assertTrue((0 until 1000 step 4).any { x -> (0 until 1000 step 4).any { y -> pixels.pixelAt(x, y) ushr 24 != 0 } })
        assertTrue(result.notes.any { "circular text" in it })
    }

    @Test fun textWithCharacterSpacingKeepsItsImage() {
        val result = read("sample_text_vertical_set.clip")
        assertTrue(result.page.elements.isEmpty())
        val layer = result.page.layers.single { it.name == "あ12ABCい" }
        val pixels = rasters.getValue(requireNotNull(layer.rasterTileSurface).manifestAssetPath).snapshot()
        assertTrue((0 until 1000 step 4).any { x -> (0 until 1000 step 4).any { y -> pixels.pixelAt(x, y) ushr 24 != 0 } })
        assertTrue(result.notes.any { "character spacing" in it })
    }

    @Test fun verticalRatiosLineSpaceAndBackgroundMap() {
        // The same CSP layer with its character spacing record emptied: everything else maps.
        val project = ClipProject.read(AndroidClipTables.open(File(temp.root, "db").also { ClipContainer.open(fixture("sample_text_vertical_set.clip")).extractDatabase(it) }))
        val row = project.layers.values.single { it.text }
        val attributes = ClipText.records(requireNotNull(row.textAttributes)).let { records ->
            val out = java.io.ByteArrayOutputStream()
            records.forEach { (id, data) ->
                val body = if (id == ClipText.SPACING) ByteArray(0) else data
                out.write(java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(id).putInt(body.size).array()); out.write(body)
            }
            out.toByteArray()
        }
        val read = ClipText.read(row.textString, attributes, false, 0, 0, 1000, 1000, 350f, "l")
        val text = (read as? ClipText.Read.Text ?: error(read.toString())).text
        assertEquals("あ12ABCい", text.text); assertTrue(text.vertical)
        assertEquals(.6f, text.horizontalRatio, 1e-5f); assertEquals(1.09f, text.verticalRatio, 1e-5f)
        assertEquals(1.174f, text.lineSpacing, 1e-5f)
        assertEquals(0x40000000L, text.backgroundArgb)
        assertEquals(2, text.tateChuYoko)
        // The column's right edge stays where CSP put it (x 817 px).
        assertEquals(817f, text.x * 1000f + text.width, .01f)
        assertNotNull(text.sourceFont)
    }
}

