package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.PageBackground
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Writes the sample page with the writer, reads it back with the importer (Android SQLite under Robolectric). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipWriterRoundTripTest {
    @get:Rule val temp = TemporaryFolder()

    private val rasters = mutableMapOf<String, PixelTileSurface>()
    private val masks = mutableMapOf<String, MaskTileSurfaceSnapshot>()
    private fun saveRaster(surface: PixelTileSurface) = RasterTileSurfaceRef("mem/${rasters.size}", surface.surfaceId, surface.logicalWidth,
        surface.logicalHeight, surface.tileSize, surface.revision).also { rasters[it.manifestAssetPath] = surface }
    private fun saveMask(mask: MaskTileSurfaceSnapshot) = MaskTileSurfaceRef("mask/${masks.size}", mask.surfaceId, mask.logicalWidth,
        mask.logicalHeight, mask.tileSize, mask.revision, mask.defaultAlpha, mask.tileCount).also { masks[it.assetPath] = mask }

    private fun written(includeBackground: Boolean = true): File =
        File(temp.root, "sample.clip").also { ClipSamplePage.write(ClipSamplePage.template, temp.root, it, includeBackground) }

    private fun readBack(file: File) = ClipImporter.import(file, temp.root, ::saveRaster, ::saveMask, AndroidClipTables::open)

    private fun byName(layers: List<InkLayer>, name: String) = layers.single { it.name == name }

    @Test fun treeNamesAndFlagsSurvive() {
        val result = readBack(written())
        val page = result.page
        assertEquals(600f, page.width); assertEquals(530f, page.height); assertEquals(350f, page.dpi)
        assertEquals(ClipSamplePage.PAPER, (page.background as PageBackground.Paper).colorArgb)
        // Same bottom-to-top order, folders after their children, as Inkloom stores them.
        assertEquals(ClipSamplePage.page.layers.map { it.name }, page.layers.map { it.name })
        val layers = page.layers
        assertEquals(LayerRole.BACKGROUND, layers[0].role); assertTrue(layers[0].visible)
        val folder = byName(layers, "フォルダー 文件夹"); val pass = byName(layers, "通過 pass")
        assertEquals(LayerRole.FOLDER, folder.role); assertFalse(folder.collapsed); assertFalse(folder.passThrough)
        assertTrue(pass.passThrough); assertTrue(pass.collapsed)
        assertEquals(folder.id, byName(layers, "base 底色").parentId)
        assertEquals(pass.id, byName(layers, "鎖 locked").parentId)
        assertNull(byName(layers, "参照 reference").parentId)
        val shade = byName(layers, "影 multiply")
        assertEquals(LayerBlendMode.MULTIPLY, shade.blendMode); assertEquals(.5f, shade.opacity, 1e-6f); assertTrue(shade.clippedToBelow)
        val locked = byName(layers, "鎖 locked")
        assertTrue(locked.locked); assertTrue(locked.alphaLock); assertEquals(LayerPaletteColor.RED, locked.paletteColor)
        assertTrue(byName(layers, "下書き 草稿").draft)
        val reference = byName(layers, "参照 reference")
        assertTrue(reference.reference); assertFalse(reference.visible); assertEquals(.75f, reference.opacity, 1f / 256)
        assertTrue(requireNotNull(byName(layers, "マスク 蒙版").mask).enabled)
        assertFalse(requireNotNull(folder.mask).enabled)
        assertTrue(result.notes.toString(), result.notes.isEmpty())
    }

    @Test fun pixelsAndMasksSurvive() {
        val page = readBack(written()).page
        for (id in listOf("draft", "base", "shade", "masked", "locked", "reference")) {
            val name = ClipSamplePage.page.layers.single { it.id == id }.name
            val surface = rasters.getValue(requireNotNull(byName(page.layers, name).rasterTileSurface).manifestAssetPath).snapshot()
            for (y in 0 until ClipSamplePage.HEIGHT step 7) for (x in 0 until ClipSamplePage.WIDTH step 5) {
                assertClose("$name at $x,$y", ClipSamplePage.pixel(id, x, y), surface.pixelAt(x, y))
            }
        }
        for ((id, name) in listOf("masked" to "マスク 蒙版", "folder" to "フォルダー 文件夹")) {
            val mask = masks.getValue(requireNotNull(byName(page.layers, name).mask?.surface).assetPath)
            for (y in 0 until ClipSamplePage.HEIGHT step 3) for (x in 0 until ClipSamplePage.WIDTH step 3) {
                assertEquals("$name mask at $x,$y", ClipSamplePage.mask(id, x, y), mask.alphaAt(x, y))
            }
        }
    }

    @Test fun hiddenPaperWhenThePaperIsLeftOut() {
        val page = readBack(written(includeBackground = false)).page
        assertFalse(page.layers[0].visible)
    }

    @Test fun lowerMipLevelsAreHalvedImages() {
        val file = written()
        val container = ClipContainer.open(file)
        val db = File(temp.root, "db.sqlite").also(container::extractDatabase)
        val project = AndroidClipTables.open(db).use { ClipProject.read(it) }
        val base = project.layers.values.single { it.name == "base 底色" }
        // Walk the render chain of "base": 600×530, 300×265, 150×132, 75×66.
        val tables = AndroidClipTables.open(db)
        val infos = tables.use { t -> t.rows("MipmapInfo", listOf("MainId", "Offscreen", "NextIndex", "ThisScale")).associateBy { it.long("MainId") } }
        val counts = AndroidClipTables.open(db).use { t -> t.rows("Mipmap", listOf("MainId", "MipmapCount", "BaseMipmapInfo")) }
        val mipmap = counts.single { it.long("MainId") == base.renderMipmap }
        val chain = generateSequence(mipmap.long("BaseMipmapInfo")) { infos.getValue(it).long("NextIndex").takeIf { n -> n != 0L } }.toList()
        assertEquals(mipmap.long("MipmapCount"), chain.size.toLong())
        assertEquals(listOf(100.0, 50.0, 25.0, 12.5), chain.map { infos.getValue(it).double("ThisScale") })
        val sizes = chain.map { ClipOffscreenAttribute.parse(requireNotNull(project.offscreens.getValue(infos.getValue(it).long("Offscreen")).attribute)) }
        assertEquals(listOf(600 to 530, 300 to 265, 150 to 132, 75 to 66), sizes.map { it.width to it.height })
        // The 50 % level decodes to the 2 × 2 average of the full level.
        val half = project.offscreens.getValue(infos.getValue(chain[1]).long("Offscreen"))
        val loader = ClipPixelLoader(container, project.copy(canvas = project.canvas.copy(width = 300, height = 265)))
        val surface = loader.use { requireNotNull(it.raster(half, 0, 0)).snapshot() }
        for ((x, y) in listOf(150 to 130, 10 to 10, 249 to 130)) {
            val expected = ClipPyramid.average(ClipSamplePage.pixel("base", 2 * x, 2 * y), ClipSamplePage.pixel("base", 2 * x + 1, 2 * y),
                ClipSamplePage.pixel("base", 2 * x, 2 * y + 1), ClipSamplePage.pixel("base", 2 * x + 1, 2 * y + 1))
            assertClose("half at $x,$y", expected, surface.pixelAt(x, y))
        }
    }

    private fun writtenAdjusted(): File = File(temp.root, "adjusted.clip").also {
        ClipSamplePage.writeAdjusted(ClipSamplePage.template, temp.root, it)
    }

    private val adjustments get() = ClipSamplePage.adjustments

    private fun layerRows(file: File): Map<String, ClipRow> {
        val db = File(temp.root, "rows-${file.name}.sqlite").also(ClipContainer.open(file)::extractDatabase)
        return AndroidClipTables.open(db).use { t ->
            t.rows("Layer", listOf("LayerName", "LayerType", "DraftLayer", "OutputAttribute", "LayerPaletteRed", "LayerPaletteGreen",
                "LayerPaletteBlue", "SpecialRenderType", "FilterLayerInfo", "FilterLayerV132", "LayerLayerMaskMipmap", "LayerVisibility"))
                .associateBy { it.string("LayerName").orEmpty() }
        }
    }

    @Test fun draftIsWrittenInTheStandardForm() {
        val rows = layerRows(written())
        val draft = rows.getValue("下書き 草稿")
        assertEquals(1L, draft.long("OutputAttribute")); assertFalse(draft.has("DraftLayer"))
        assertFalse(rows.getValue("base 底色").has("OutputAttribute"))
    }

    @Test fun colourTagsUseTheStandardTagColours() {
        val locked = layerRows(written()).getValue("鎖 locked")
        assertEquals(listOf(0xFFFFFFFFL, 0x5A5A5A5AL, 0x5A5A5A5AL),
            listOf("LayerPaletteRed", "LayerPaletteGreen", "LayerPaletteBlue").map { locked.long(it) and 0xFFFFFFFFL })
    }

    @Test fun correctionLayersAreWrittenAsClipCorrectionLayers() {
        val file = writtenAdjusted()
        val rows = layerRows(file)
        adjustments.forEach { adjustment ->
            val row = rows.getValue("補正 ${adjustment.kind}")
            assertEquals(4098L, row.long("LayerType")); assertEquals(13L, row.long("SpecialRenderType"))
            assertTrue(row.long("LayerLayerMaskMipmap") != 0L)
            assertTrue(java.util.Arrays.equals(ClipCorrection.encode(adjustment), row.blob("FilterLayerInfo")))
            assertEquals(if (adjustment.kind == LayerAdjustmentKind.GRADIENT_MAP) 1L else 0L, row.long("FilterLayerV132"))
        }
        // As in CSP's own files: the render surface has no chunk, the mask has pixels (CSP reports a chunkless mask as damaged).
        val db = File(temp.root, "project.sqlite").also(ClipContainer.open(file)::extractDatabase)
        val project = AndroidClipTables.open(db).use { ClipProject.read(it) }
        project.layers.values.filter { it.name.startsWith("補正") }.forEach { row ->
            val render = requireNotNull(project.fullOffscreen(row.renderMipmap)); val mask = requireNotNull(project.fullOffscreen(row.maskMipmap))
            assertFalse(row.name, render.externalId in project.externalOffsets)
            assertTrue(row.name, mask.externalId in project.externalOffsets)
        }
        val page = readBack(file).page
        assertEquals(255, masks.getValue(requireNotNull(byName(page.layers, "補正 INVERT").mask?.surface).assetPath).alphaAt(300, 260))
        adjustments.forEachIndexed { i, adjustment ->
            val layer = byName(page.layers, "補正 ${adjustment.kind}")
            assertEquals(LayerRole.ADJUSTMENT, layer.role); assertEquals(i != 1, layer.visible); assertEquals(i == 2, layer.clippedToBelow)
            assertEquals(adjustment.kind, layer.adjustment?.kind)
        }
        assertEquals(byName(page.layers, "フォルダー 文件夹").id, byName(page.layers, "補正 CURVES").parentId)
        assertEquals(.65f, byName(page.layers, "補正 CURVES").adjustment!!.curve[1].output, 1e-4f)
        assertEquals(4, byName(page.layers, "補正 POSTERIZE").adjustment!!.posterizeLevels)
    }

    private fun assertClose(message: String, expected: Int, actual: Int) {
        for (shift in listOf(24, 16, 8, 0)) {
            val e = expected ushr shift and 255; val a = actual ushr shift and 255
            if (kotlin.math.abs(e - a) > 2) throw AssertionError("$message: expected ${Integer.toHexString(expected)} got ${Integer.toHexString(actual)}")
        }
    }
}
