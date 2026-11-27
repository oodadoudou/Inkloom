package app.inkloom

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkDocument
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerMask
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.PageBackground
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.RasterFileFormat
import app.inkloom.document.clip.ClipContainer
import app.inkloom.document.defaultInkLayers
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Clip Studio export through the app's export service (template from the APK's assets, layers
 * rendered by the page renderer, Android SQLite), read back through the artwork import.
 */
@RunWith(AndroidJUnit4::class)
class ClipExportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    /**
     * 300 × 280 px: cream paper, a folder (closed) holding a red square and a clipped multiply
     * layer, a masked green layer, a locked CJK-named layer and a draft. Returns the release hook.
     */
    private fun page(): Pair<InkPage, () -> Unit> {
        fun raster(color: Int, left: Int, top: Int, right: Int, bottom: Int) = assets.saveRasterTileSurface(PixelTileSurface(300, 280).apply {
            beginWrite("fixture").run { for (y in top until bottom) for (x in left until right) setPixel(x, y, color); commit().close() }
        })
        val red = raster(0xFFE02020.toInt(), 20, 20, 200, 200)
        val blue = raster(0xFF2040E0.toInt(), 100, 100, 280, 260)
        val green = raster(0xFF20B040.toInt(), 0, 0, 300, 280)
        val mask = assets.saveMaskTileSurface(MaskTileSurface(300, 280).apply {
            beginWrite("fixture").run { for (y in 0 until 280) for (x in 0 until 150) setAlpha(x, y, 255); commit().close() }
        }.snapshot())
        val folder = InkLayer(name = "フォルダー", role = LayerRole.FOLDER, collapsed = true)
        val page = InkPage(width = 300f, height = 280f, dpi = 350f, background = PageBackground.Paper(colorArgb = 0xFFF4EBDD),
            layers = defaultInkLayers().filter { it.role == LayerRole.BACKGROUND } + listOf(
                InkLayer(name = "base", parentId = folder.id, rasterTileSurface = red),
                InkLayer(name = "shade", parentId = folder.id, rasterTileSurface = blue, blendMode = LayerBlendMode.MULTIPLY, clippedToBelow = true, opacity = .5f),
                folder,
                InkLayer(name = "蒙版", rasterTileSurface = green, mask = LayerMask(surface = mask)),
                InkLayer(name = "鎖", rasterTileSurface = red, locked = true, paletteColor = LayerPaletteColor.BLUE),
                InkLayer(name = "draft", rasterTileSurface = blue, draft = true),
            ))
        return page to {
            listOf(red, blue, green).forEach(assets::releaseRasterTileReservation); assets.releaseAssetReservation(mask.assetPath)
        }
    }

    @Test fun aPageRoundTripsThroughClipStudioFormat() {
        val (page, release) = page()
        val file = File(context.cacheDir, "export-${System.nanoTime()}.clip")
        try {
            assets.exportPageRaster(page, Uri.fromFile(file), PageRasterExportOptions(300, 280, format = RasterFileFormat.CLIP))
            assertTrue(ClipContainer.isClip(file))
            val back = assets.importArtwork(Uri.fromFile(file), file.name).pages.single()
            assertEquals(listOf(page.layers.first().name, "base", "shade", "フォルダー", "蒙版", "鎖", "draft"), back.layers.map { it.name })
            assertEquals(0xFFF4EBDDL, (back.background as PageBackground.Paper).colorArgb)
            val folder = back.layers.single { it.name == "フォルダー" }
            assertTrue(folder.collapsed)
            val shade = back.layers.single { it.name == "shade" }
            assertEquals(folder.id, shade.parentId); assertTrue(shade.clippedToBelow); assertEquals(LayerBlendMode.MULTIPLY, shade.blendMode)
            assertTrue(back.layers.single { it.name == "鎖" }.locked)
            assertEquals(LayerPaletteColor.BLUE, back.layers.single { it.name == "鎖" }.paletteColor)
            // Draft layers stay drafts in .clip, whatever the draft export option says.
            assertTrue(back.layers.single { it.name == "draft" }.draft)
            val base = assets.loadRasterTileSurface(requireNotNull(back.layers.single { it.name == "base" }.rasterTileSurface)).snapshot()
            assertEquals(0xFFE02020.toInt(), base.pixelAt(50, 50)); assertEquals(0, base.pixelAt(250, 250))
            val masked = back.layers.single { it.name == "蒙版" }
            val mask = assets.loadMaskTileSurface(requireNotNull(masked.mask?.surface)).snapshot()
            assertEquals(255, mask.alphaAt(10, 10)); assertEquals(0, mask.alphaAt(200, 10))
        } finally { file.delete(); release() }
    }

    @Test fun aNotebookExportsOneClipPerPage() {
        val (page, release) = page()
        val file = File(context.cacheDir, "pages-${System.nanoTime()}.zip")
        try {
            assets.exportPages(InkDocument(title = "Book", pages = listOf(page, page.copy(id = "second"))), Uri.fromFile(file),
                PageRasterExportOptions(format = RasterFileFormat.CLIP))
            ZipFile(file).use { zip ->
                val names = zip.entries().asSequence().map { it.name }.toList()
                assertEquals(listOf("001.clip", "002.clip"), names)
                val head = zip.getInputStream(zip.getEntry("002.clip")).use { it.readNBytes(8) }
                assertTrue(ClipContainer.isClipHeader(head))
            }
        } finally { file.delete(); release() }
    }

    @Test fun correctionLayersAreKept() {
        val (page, release) = page()
        val file = File(context.cacheDir, "corrected-${System.nanoTime()}.clip")
        try {
            val posterize = app.inkloom.document.LayerAdjustment(kind = app.inkloom.document.LayerAdjustmentKind.POSTERIZE, posterizeLevels = 5)
            val withCorrection = page.copy(layers = page.layers + InkLayer(name = "posterize", role = LayerRole.ADJUSTMENT, adjustment = posterize))
            assets.exportPageRaster(withCorrection, Uri.fromFile(file), PageRasterExportOptions(300, 280, format = RasterFileFormat.CLIP))
            val back = assets.importArtwork(Uri.fromFile(file), file.name).pages.single().layers.single { it.name == "posterize" }
            assertEquals(LayerRole.ADJUSTMENT, back.role); assertEquals(posterize, back.adjustment)
        } finally { file.delete(); release() }
    }

    /**
     * Writes the fixture page to the app's external files directory as `clip-samples/inkloom_device.clip`
     * for opening in Clip Studio Paint (adb pull /sdcard/Android/data/app.inkloom.debug/files/clip-samples/).
     */
    @Test fun writesADeviceSampleForClipStudio() {
        val (page, release) = page()
        try {
            val directory = File(requireNotNull(context.getExternalFilesDir(null)), "clip-samples").apply { mkdirs() }
            val file = File(directory, "inkloom_device.clip")
            assets.exportPageRaster(page, Uri.fromFile(file), PageRasterExportOptions(300, 280, format = RasterFileFormat.CLIP))
            assertTrue(file.length() > 0)
        } finally { release() }
    }
}
