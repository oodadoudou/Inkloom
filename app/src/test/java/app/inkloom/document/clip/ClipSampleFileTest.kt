package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.MaskTileSurfaceRef
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Sample .clip files made or re-saved by hand (Traditional Chinese UI, so default names are
 * 圖層 n / 資料夾 n), read with the importer (docs/clip-psd-format.md §8):
 * - sample_flags_adjust: 圖層 2 locked, 圖層 3 transparency locked, 圖層 4 draft, 圖層 5
 *   reference, 資料夾 1 open holding 圖層 6 (a pen stroke), 資料夾 2 closed with the blue tag
 *   holding 圖層 7, then one correction layer of each of the nine kinds inside 資料夾 1;
 * - sample_tags: 圖層 2–6 tagged red, orange, yellow, green, violet; a gradient map; a hidden
 *   colour balance;
 * - sample_resaved_inkloom: Inkloom's [ClipSamplePage] opened in a .clip editor, a stroke drawn on
 *   "マスク 蒙版", a new layer 圖層 1 with a stroke on top, saved.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ClipSampleFileTest {
    @get:Rule val temp = TemporaryFolder()

    private val rasters = mutableMapOf<String, PixelTileSurface>()
    private fun saveRaster(surface: PixelTileSurface) = RasterTileSurfaceRef("mem/${rasters.size}", surface.surfaceId, surface.logicalWidth,
        surface.logicalHeight, surface.tileSize, surface.revision).also { rasters[it.manifestAssetPath] = surface }
    private fun saveMask(mask: MaskTileSurfaceSnapshot) = MaskTileSurfaceRef("mask/x", mask.surfaceId, mask.logicalWidth,
        mask.logicalHeight, mask.tileSize, mask.revision, mask.defaultAlpha, mask.tileCount)

    private fun read(name: String): ClipImportResult {
        val file = File(temp.root, name).apply {
            writeBytes(requireNotNull(ClipSampleFileTest::class.java.getResourceAsStream("/clip/$name")) { "fixture $name missing" }.use { it.readBytes() })
        }
        return ClipImporter.import(file, temp.root, ::saveRaster, ::saveMask, AndroidClipTables::open)
    }

    private fun List<InkLayer>.named(name: String) = single { it.name == name }
    private fun pixels(layer: InkLayer) = rasters.getValue(requireNotNull(layer.rasterTileSurface).manifestAssetPath).snapshot()

    @Test fun lockFlagsDraftReferenceAndFolders() {
        val layers = read("sample_flags_adjust.clip").page.layers
        layers.named("圖層 2").let { assertTrue(it.locked); assertFalse(it.alphaLock) }
        layers.named("圖層 3").let { assertFalse(it.locked); assertTrue(it.alphaLock) }
        layers.named("圖層 4").let { assertTrue(it.draft); assertFalse(it.reference) }
        layers.named("圖層 5").let { assertTrue(it.reference); assertFalse(it.draft) }
        val open = layers.named("資料夾 1"); val closed = layers.named("資料夾 2")
        assertFalse(open.collapsed); assertTrue(closed.collapsed)
        assertEquals(LayerPaletteColor.BLUE, closed.paletteColor)
        assertEquals(LayerPaletteColor.NONE, open.paletteColor)
        assertEquals(open.id, closed.parentId); assertEquals(closed.id, layers.named("圖層 7").parentId)
        val stroke = pixels(layers.named("圖層 6"))
        assertTrue((0 until 1000 step 2).any { x -> (0 until 1000 step 2).any { y -> stroke.pixelAt(x, y) ushr 24 != 0 } })
    }

    @Test fun everyCorrectionKindMapsWithItsValues() {
        val result = read("sample_flags_adjust.clip")
        val layers = result.page.layers
        val folder = layers.named("資料夾 1").id
        fun adjustment(name: String) = layers.named(name).also {
            assertEquals(LayerRole.ADJUSTMENT, it.role); assertEquals(folder, it.parentId); assertTrue(it.visible)
        }.adjustment!!
        assertEquals(5, adjustment("色調分離 1").posterizeLevels)
        assertEquals(130 / 255f, adjustment("閾值 1").threshold, 1e-6f)
        assertEquals(LayerAdjustmentKind.INVERT, adjustment("色調反轉 1").kind)
        adjustment("亮度・對比度 1").let { assertEquals(.03f, it.brightness, 1e-6f); assertEquals(-.02f, it.contrast, 1e-6f) }
        adjustment("色相・彩度・明度 1").let { assertEquals(4f, it.hueDegrees); assertEquals(-.03f, it.saturation, 1e-6f); assertEquals(.02f, it.luminosity, 1e-6f) }
        adjustment("色階 1").let { assertEquals(LayerAdjustmentKind.LEVELS, it.kind); assertEquals(.142f, it.inputBlack, .001f) }
        adjustment("色調曲線 1").let { assertEquals(LayerAdjustmentKind.CURVES, it.kind); assertEquals(3, it.curve.size) }
        adjustment("色彩平衡 1").let { assertEquals(.145f, it.midtonesRed, 1e-6f) }
        adjustment("漸層對應 1").let { assertEquals(LayerAdjustmentKind.GRADIENT_MAP, it.kind); assertEquals(2, it.gradient.size) }
        assertTrue(result.notes.toString(), result.notes.none { it.contains("correction") })
    }

    @Test fun colourTagsAndHiddenCorrection() {
        val layers = read("sample_tags.clip").page.layers
        assertEquals(listOf(LayerPaletteColor.RED, LayerPaletteColor.ORANGE, LayerPaletteColor.YELLOW, LayerPaletteColor.GREEN, LayerPaletteColor.VIOLET),
            (2..6).map { layers.named("圖層 $it").paletteColor })
        assertEquals(LayerPaletteColor.NONE, layers.named("圖層 1").paletteColor)
        assertEquals(6, layers.named("漸層對應 1").adjustment?.gradient?.size)
        layers.named("色彩平衡 1").let { assertFalse(it.visible); assertEquals(.185f, it.adjustment!!.shadowsBlue, 1e-6f) }
    }

    @Test fun inkloomFileResavedAsClipKeepsLayersAndPixels() {
        val result = read("sample_resaved_inkloom.clip")
        val layers = result.page.layers
        assertEquals(ClipSamplePage.page.layers.map { it.name } + "圖層 1", layers.map { it.name })
        assertTrue(layers.named("下書き 草稿").draft)
        assertTrue(layers.named("参照 reference").let { it.reference && !it.visible })
        layers.named("鎖 locked").let { assertTrue(it.locked && it.alphaLock); assertEquals(LayerPaletteColor.RED, it.paletteColor) }
        assertTrue(layers.named("通過 pass").let { it.passThrough && it.collapsed })
        assertFalse(requireNotNull(layers.named("フォルダー 文件夹").mask).enabled)
        assertNotNull(layers.named("マスク 蒙版").mask)
        // Untouched layers keep their pixels exactly.
        for (id in listOf("draft", "base", "shade", "locked", "reference")) {
            val name = ClipSamplePage.page.layers.single { it.id == id }.name
            val surface = pixels(layers.named(name))
            for (y in 0 until ClipSamplePage.HEIGHT step 7) for (x in 0 until ClipSamplePage.WIDTH step 5) {
                assertClose("$name at $x,$y", ClipSamplePage.pixel(id, x, y), surface.pixelAt(x, y))
            }
        }
        // The stroke added to "マスク 蒙版" lies within x 40..290, y 340..500; elsewhere it is unchanged.
        val masked = pixels(layers.named("マスク 蒙版"))
        var changed = 0
        for (y in 0 until ClipSamplePage.HEIGHT step 3) for (x in 0 until ClipSamplePage.WIDTH step 3) {
            val inside = x in 40..290 && y in 340..500
            if (!inside) assertClose("マスク 蒙版 at $x,$y", ClipSamplePage.pixel("masked", x, y), masked.pixelAt(x, y))
            else if (masked.pixelAt(x, y) != ClipSamplePage.pixel("masked", x, y)) changed++
        }
        assertTrue("the added stroke is on マスク 蒙版", changed > 20)
        val added = pixels(layers.named("圖層 1"))
        assertTrue((0 until ClipSamplePage.WIDTH step 2).any { x -> (0 until ClipSamplePage.HEIGHT step 2).any { y -> added.pixelAt(x, y) ushr 24 != 0 } })
    }

    private fun assertClose(message: String, expected: Int, actual: Int) {
        for (shift in listOf(24, 16, 8, 0)) {
            val e = expected ushr shift and 255; val a = actual ushr shift and 255
            if (kotlin.math.abs(e - a) > 2) throw AssertionError("$message: expected ${Integer.toHexString(expected)} got ${Integer.toHexString(actual)}")
        }
    }
}
