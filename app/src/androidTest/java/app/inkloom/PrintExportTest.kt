package app.inkloom

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.ExportColorMode
import app.inkloom.document.InkDocument
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.PageBackground
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.PdfExportOptions
import app.inkloom.document.PsdRasterCodec
import app.inkloom.document.RasterFileFormat
import app.inkloom.document.defaultInkLayers
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Print-ready output: PDF resolution, page batches, grey and black-and-white, large PSD. */
@RunWith(AndroidJUnit4::class)
class PrintExportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    /** A [width] × [height] page with the left half painted [color]. */
    private fun page(width: Int, height: Int, dpi: Float, color: Int, pixelArt: Boolean = false): Pair<InkPage, () -> Unit> {
        val surface = PixelTileSurface(width, height)
        surface.beginWrite("fixture").run { for (y in 0 until height) for (x in 0 until width / 2) setPixel(x, y, color); commit().close() }
        val ref = assets.saveRasterTileSurface(surface)
        val page = InkPage(width = width.toFloat(), height = height.toFloat(), dpi = dpi, pixelArt = pixelArt,
            background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            layers = defaultInkLayers() + InkLayer(id = "print-fixture", name = "Ink", rasterTileSurface = ref))
        return page to { assets.releaseRasterTileReservation(ref) }
    }

    @Test fun pdfPagesKeepTheirPaperSizeAndRenderAtTheChosenDpi() {
        val (page, release) = page(200, 300, 100f, Color.RED)
        val file = File(context.cacheDir, "print-${System.nanoTime()}.pdf")
        try {
            file.outputStream().use { assets.exportPdf(InkDocument(title = "Print", pages = listOf(page, page)), it, PdfExportOptions(300)) }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    assertEquals(2, renderer.pageCount)
                    renderer.openPage(0).use { pdfPage ->
                        // 2 × 3 inches is 144 × 216 points.
                        assertEquals(144, pdfPage.width); assertEquals(216, pdfPage.height)
                        val bitmap = Bitmap.createBitmap(144, 216, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                        pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        assertEquals(Color.RED, bitmap.getPixel(20, 100)); assertEquals(Color.WHITE, bitmap.getPixel(120, 100))
                        bitmap.recycle()
                    }
                }
            }
            // The image inside is 3× the page pixels: 600 × 900.
            assertTrue(String(file.readBytes(), Charsets.ISO_8859_1).contains("/Width 600 /Height 900"))
        } finally { file.delete(); release() }
    }

    @Test fun batchZipHoldsEveryPageInOrderInMonochrome() {
        val (first, releaseFirst) = page(40, 20, 300f, 0xff404040.toInt())
        val (second, releaseSecond) = page(60, 30, 300f, 0xffc0c0c0.toInt())
        val file = File(context.cacheDir, "pages-${System.nanoTime()}.zip")
        try {
            assets.exportPages(InkDocument(title = "Comic", pages = listOf(first, second)), Uri.fromFile(file),
                PageRasterExportOptions(format = RasterFileFormat.PNG, colorMode = ExportColorMode.MONOCHROME))
            ZipFile(file).use { zip ->
                assertEquals(listOf("001.png", "002.png"), zip.entries().toList().map { it.name })
                val dark = zip.getInputStream(zip.getEntry("001.png")).use(BitmapFactory::decodeStream)
                assertEquals(40, dark.width); assertEquals(Color.BLACK, dark.getPixel(5, 5)); assertEquals(Color.WHITE, dark.getPixel(35, 5))
                val light = zip.getInputStream(zip.getEntry("002.png")).use(BitmapFactory::decodeStream)
                assertEquals(60, light.width); assertEquals(Color.WHITE, light.getPixel(5, 5))
                dark.recycle(); light.recycle()
            }
        } finally { file.delete(); releaseFirst(); releaseSecond() }
    }

    @Test fun grayscaleTiffAndPixelArtBatchStayAtNativeSize() {
        val (page, release) = page(8, 8, 72f, Color.RED, pixelArt = true)
        val file = File(context.cacheDir, "pixel-pages-${System.nanoTime()}.zip")
        try {
            assets.exportPages(InkDocument(title = "Sprite", pages = listOf(page)), Uri.fromFile(file),
                PageRasterExportOptions(format = RasterFileFormat.TIFF, colorMode = ExportColorMode.GRAYSCALE))
            ZipFile(file).use { zip ->
                val tiff = File(context.cacheDir, "pixel-${System.nanoTime()}.tif")
                try {
                    zip.getInputStream(zip.getEntry("001.tif")).use { input -> tiff.outputStream().use(input::copyTo) }
                    val image = app.inkloom.document.TiffRasterCodec.read(tiff).single()
                    assertEquals(8, image.width)
                    // Red's Rec. 709 luma is 54.
                    assertEquals(0xff363636.toInt(), image.pixels[0])
                } finally { tiff.delete() }
            }
        } finally { file.delete(); release() }
    }

    @Test fun psdExportsAnA4PageAt600Dpi() {
        val width = 4961; val height = 7016
        val surface = PixelTileSurface(width, height)
        surface.beginWrite("line").run { for (y in 1000 until 1010) for (x in 500 until 4500) setPixel(x, y, Color.BLACK); commit().close() }
        val ref = assets.saveRasterTileSurface(surface)
        val page = InkPage(width = width.toFloat(), height = height.toFloat(), dpi = 600f,
            layers = defaultInkLayers() + InkLayer(id = "line", name = "Line", rasterTileSurface = ref))
        val file = File(context.cacheDir, "a4-${System.nanoTime()}.psd")
        try {
            assets.exportPageRaster(page, Uri.fromFile(file), PageRasterExportOptions(width, height, includeBackground = false, format = RasterFileFormat.PSD))
            val image = PsdRasterCodec.read(file)
            assertEquals(width, image.width); assertEquals(height, image.height)
            val line = image.layers.single { it.name == "Line" }
            assertEquals(1000, line.top); assertEquals(4000, line.width)
            assertEquals(Color.BLACK, line.pixels[0])
        } finally { file.delete(); assets.releaseRasterTileReservation(ref) }
    }
}
