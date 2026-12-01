package app.inkloom

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.PageBackground
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.defaultInkLayers
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PixelExportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    @Test fun pixelArtExportsAsHardSquareBlocks() {
        // An 8 × 8 checkerboard of red and blue.
        val source = PixelTileSurface(8, 8)
        source.beginWrite("checker").run {
            for (y in 0 until 8) for (x in 0 until 8) setPixel(x, y, if ((x + y) % 2 == 0) Color.RED else Color.BLUE)
            commit().close()
        }
        val reference = assets.saveRasterTileSurface(source)
        val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true,
            background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            layers = defaultInkLayers() + InkLayer(id = "checker", name = "Checker", rasterTileSurface = reference))
        val file = File(context.cacheDir, "pixel-export.png")
        try {
            assets.exportPagePng(page, Uri.fromFile(file), PageRasterExportOptions(width = 32, height = 32, includeBackground = false))
            val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path))
            assertEquals(32, bitmap.width)
            for (y in 0 until 32) for (x in 0 until 32) {
                val expected = if ((x / 4 + y / 4) % 2 == 0) Color.RED else Color.BLUE
                assertEquals("pixel ($x, $y)", expected, bitmap.getPixel(x, y))
            }
            bitmap.recycle()
        } finally {
            file.delete()
            assets.releaseRasterTileReservation(reference)
        }
    }

    private fun cel(color: Int): app.inkloom.document.RasterTileSurfaceRef {
        val surface = PixelTileSurface(8, 8)
        surface.beginWrite("cel").run {
            for (y in 0 until 8) for (x in 0 until 8) if (x == y) setPixel(x, y, color)
            commit().close()
        }
        return assets.saveRasterTileSurface(surface)
    }

    @Test fun pixelAnimationsExportAsApngAndSpriteSheetAtWholeScales() {
        val red = cel(Color.RED); val blue = cel(Color.BLUE)
        val folder = InkLayer(id = "walk", name = "Walk", role = app.inkloom.document.LayerRole.FOLDER)
        val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true, layers = listOf(
            folder.copy(animation = app.inkloom.document.AnimationFolder(frameRate = 4,
                cels = listOf(app.inkloom.document.AnimationCel("a", 1), app.inkloom.document.AnimationCel("b", 2)))),
            InkLayer(id = "a", name = "A", parentId = "walk", rasterTileSurface = red),
            InkLayer(id = "b", name = "B", parentId = "walk", rasterTileSurface = blue, visible = false)))
        try {
            assertEquals("4× of 8 px", 4, app.inkloom.document.AnimationExport.pixelScale(8, 8, 32))
            val apng = java.io.ByteArrayOutputStream().also { app.inkloom.document.AnimationExport.writeApng(assets, page, "walk", app.inkloom.document.AnimationExportOptions(32), it) }.toByteArray()
            val text = String(apng, Charsets.ISO_8859_1)
            org.junit.Assert.assertTrue("animated PNG", text.contains("acTL") && text.contains("fdAT"))
            val first = requireNotNull(BitmapFactory.decodeByteArray(apng, 0, apng.size))
            assertEquals(32, first.width)
            // The first frame's diagonal, as hard 4 × 4 blocks.
            assertEquals(Color.RED, first.getPixel(5, 6)); assertEquals(Color.RED, first.getPixel(31, 28))
            org.junit.Assert.assertNotEquals(Color.RED, first.getPixel(8, 3))
            first.recycle()

            val zip = java.io.ByteArrayOutputStream().also { app.inkloom.document.AnimationExport.writeSheet(assets, page, "walk", app.inkloom.document.AnimationExportOptions(32), "walk", it) }.toByteArray()
            val entries = mutableMapOf<String, ByteArray>()
            java.util.zip.ZipInputStream(zip.inputStream()).use { input ->
                generateSequence { input.nextEntry }.forEach { entries[it.name] = input.readBytes() }
            }
            val sheet = requireNotNull(BitmapFactory.decodeByteArray(entries.getValue("walk.png"), 0, entries.getValue("walk.png").size))
            assertEquals(64, sheet.width); assertEquals(32, sheet.height)
            assertEquals(Color.RED, sheet.getPixel(1, 1)); assertEquals(Color.BLUE, sheet.getPixel(33, 1))
            sheet.recycle()
            val json = String(entries.getValue("walk.json"))
            org.junit.Assert.assertTrue(json, json.contains("\"x\": 32") && json.contains("\"duration\": 500") && json.contains("\"scale\": \"4\""))
        } finally {
            assets.releaseRasterTileReservation(red); assets.releaseRasterTileReservation(blue)
        }
    }

    @Test fun pixelFiltersRunOnLayerSurfacesAsHardPixels() {
        val source = PixelTileSurface(5, 5)
        source.beginWrite("dot").run { setPixel(2, 2, Color.RED); commit().close() }
        val effect = app.inkloom.settings.RasterFilterPreset(kind = app.inkloom.settings.RasterFilterPreset.FIRST_PIXEL_KIND, colorArgb = Color.BLACK).effect()
        val result = app.inkloom.engine.v5.tools.RasterImageFilter.apply(source.snapshot(), effect)
        assertEquals(Color.RED, result.pixelAt(2, 2))
        listOf(2 to 1, 1 to 2, 3 to 2, 2 to 3).forEach { (x, y) -> assertEquals("outline at ($x, $y)", Color.BLACK, result.pixelAt(x, y)) }
        assertEquals(0, result.pixelAt(1, 1) ushr 24)
    }

    @Test fun motionHelpersAndSpriteSheetsAddCelsAsOneEdit() {
        val ink = cel(Color.RED)
        val folder = InkLayer(id = "walk", name = "Walk", role = app.inkloom.document.LayerRole.FOLDER,
            animation = app.inkloom.document.AnimationFolder(cels = listOf(app.inkloom.document.AnimationCel("a")), current = "a"))
        val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true,
            layers = listOf(folder, InkLayer(id = "a", name = "A", parentId = "walk", rasterTileSurface = ink)))
        val bob = app.inkloom.document.AnimationGenerate.motion(assets, page, "walk", app.inkloom.pixel.MotionHelpers.Kind.BOB, "Bob")
        try {
            val after = bob.edit.after
            val cels = after.layers.first { it.id == "walk" }.animation!!.cels
            assertEquals("the cel plus four bob frames", 5, cels.size)
            val second = assets.loadRasterTileSurface(requireNotNull(after.layers.first { it.id == cels[2].layerId }.rasterTileSurface))
            // The diagonal moved up a pixel: (3, 3) is now at (3, 2).
            assertEquals(Color.RED, second.pixelAt(3, 2))
            assertEquals(requireNotNull(bob.edit.apply(page, false)), after)
        } finally { bob.close() }
        // A 17 × 8 sheet: two 8 × 8 frames with a one-pixel gap.
        val sheet = IntArray(17 * 8).also { it[0] = Color.BLUE; it[9] = Color.BLUE }
        val cut = app.inkloom.document.AnimationGenerate.sheet(assets, page, "walk", sheet, 17, 8, "Frame")
        try {
            val cels = cut.edit.after.layers.first { it.id == "walk" }.animation!!.cels
            assertEquals(3, cels.size)
            val first = assets.loadRasterTileSurface(requireNotNull(cut.edit.after.layers.first { it.id == cels[1].layerId }.rasterTileSurface))
            assertEquals(Color.BLUE, first.pixelAt(0, 0))
        } finally { cut.close(); assets.releaseRasterTileReservation(ink) }
    }

    @Test fun widePixelsExportTwiceAsWide() {
        val red = cel(Color.RED)
        val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true, pixelAspect = 2f,
            layers = defaultInkLayers() + InkLayer(id = "d", name = "D", rasterTileSurface = red))
        try {
            val rendered = app.inkloom.document.AnimationExport.render(assets, page, 8)
            assertEquals(16, rendered.width); assertEquals(8, rendered.height)
            // The diagonal pixel (3, 3) becomes a 2 × 1 block.
            assertEquals(Color.RED, rendered.pixels[3 * 16 + 6]); assertEquals(Color.RED, rendered.pixels[3 * 16 + 7])
        } finally { assets.releaseRasterTileReservation(red) }
    }

    @Test fun aPixelPageExportsAsATiledMapWithADeduplicatedTileset() {
        val surface = PixelTileSurface(8, 4)
        surface.beginWrite("tiles").run {
            // Two identical 4 × 4 tiles side by side.
            for (y in 0 until 4) { setPixel(y, y, Color.RED); setPixel(4 + y, y, Color.RED) }
            commit().close()
        }
        val ref = assets.saveRasterTileSurface(surface)
        val page = InkPage(width = 8f, height = 4f, dpi = 72f, pixelArt = true, layers = defaultInkLayers() + InkLayer(id = "g", name = "Ground", rasterTileSurface = ref))
        val out = File(context.cacheDir, "map.tiled.zip")
        try {
            app.inkloom.document.RasterFormatService(context, assets).export(page, Uri.fromFile(out),
                PageRasterExportOptions(format = app.inkloom.document.RasterFileFormat.TILED, tileSize = 4))
            val entries = mutableMapOf<String, ByteArray>()
            java.util.zip.ZipInputStream(out.inputStream()).use { input -> generateSequence { input.nextEntry }.forEach { entries[it.name] = input.readBytes() } }
            val tiles = requireNotNull(BitmapFactory.decodeByteArray(entries.getValue("tiles.png"), 0, entries.getValue("tiles.png").size))
            assertEquals("one tile for both cells", 4, tiles.width)
            tiles.recycle()
            val json = String(entries.getValue("map.tmj"))
            org.junit.Assert.assertTrue(json, json.contains("\"data\":[1,1]") && json.contains("\"name\":\"Ground\""))
        } finally { out.delete(); assets.releaseRasterTileReservation(ref) }
    }
}
