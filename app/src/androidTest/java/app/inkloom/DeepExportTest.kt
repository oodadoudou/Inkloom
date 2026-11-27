package app.inkloom

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.color.PageColorManagement
import app.inkloom.document.ComicBinding
import app.inkloom.document.ComicMargins
import app.inkloom.document.ComicSetup
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.EpubExportOptions
import app.inkloom.document.ExportColorMode
import app.inkloom.document.InkDocument
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerRole
import app.inkloom.document.MonochromeOptions
import app.inkloom.document.PageBackground
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.PdfExportOptions
import app.inkloom.document.PsdRasterCodec
import app.inkloom.document.RasterFileFormat
import app.inkloom.document.defaultInkLayers
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** PSB and 16-bit PSD, grey and 1-bit output, and EPUB export through the app's export service. */
@RunWith(AndroidJUnit4::class)
class DeepExportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    /** A page with a folder holding a [color] square; the reference is released by the returned function. */
    private fun page(width: Int, height: Int, color: Int, highPrecision: Boolean = false): Pair<InkPage, () -> Unit> {
        val surface = PixelTileSurface(width, height)
        surface.beginWrite("fixture").run { for (y in 0 until height / 2) for (x in 0 until width / 2) setPixel(x, y, color); commit().close() }
        val ref = assets.saveRasterTileSurface(surface)
        val folder = InkLayer(name = "Inks", role = LayerRole.FOLDER, blendMode = LayerBlendMode.MULTIPLY)
        val ink = InkLayer(name = "Line", parentId = folder.id, rasterTileSurface = ref, locked = true)
        val glow = InkLayer(name = "Glow", rasterTileSurface = ref, blendMode = LayerBlendMode.ADD_GLOW, visible = false)
        val page = InkPage(width = width.toFloat(), height = height.toFloat(), dpi = 600f, background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            colorManagement = PageColorManagement(highPrecision = highPrecision),
            layers = defaultInkLayers().filter { it.role == LayerRole.BACKGROUND } + listOf(ink, folder, glow))
        return page to { assets.releaseRasterTileReservation(ref) }
    }

    private fun header(file: File): IntArray = RandomAccessFile(file, "r").use { input ->
        input.seek(4); val version = input.readUnsignedShort(); input.seek(22)
        intArrayOf(version, input.readUnsignedShort(), input.readUnsignedShort())
    }

    @Test fun sixteenBitPsbOfAHighPrecisionPageKeepsLayersInPsdOrder() {
        val (page, release) = page(64, 48, 0xff808080.toInt(), highPrecision = true)
        val file = File(context.cacheDir, "deep-${System.nanoTime()}.psb")
        try {
            assets.exportPageRaster(page, Uri.fromFile(file), PageRasterExportOptions(64, 48, format = RasterFileFormat.PSB, deepColor = true))
            assertEquals(listOf(2, 16, 3), header(file).toList())
            val image = PsdRasterCodec.read(file)
            assertEquals(600f, image.dpi, .01f)
            // Bottom to top: Paper, the group's divider, its child, the folder record, then Glow.
            assertEquals(listOf("Paper", PsdRasterCodec.GROUP_DIVIDER, "Line", "Inks", "Glow"), image.layers.map { it.name })
            val line = image.layers[2]
            assertTrue(line.locked); assertEquals(128f, (line.pixels[0] and 255).toFloat(), 1f)
            assertEquals("mul ", image.layers[3].blend); assertTrue(!image.layers[4].transparencyShapes)
            val reopened = assets.importArtwork(Uri.fromFile(file), file.name).pages.single()
            val folder = reopened.layers.single { it.role == LayerRole.FOLDER }
            assertEquals(folder.id, reopened.layers.single { it.name == "Line" }.parentId)
            assertEquals(LayerBlendMode.ADD_GLOW, reopened.layers.single { it.name == "Glow" }.blendMode)
            assertEquals("Glow", reopened.layers.last().name)
        } finally { file.delete(); release() }
    }

    @Test fun grayscaleAndMonochromePsdUseGrayAndBitmapModes() {
        val (page, release) = page(40, 40, Color.RED)
        val gray = File(context.cacheDir, "gray-${System.nanoTime()}.psd")
        val mono = File(context.cacheDir, "mono-${System.nanoTime()}.psd")
        try {
            assets.exportPageRaster(page, Uri.fromFile(gray), PageRasterExportOptions(40, 40, format = RasterFileFormat.PSD, colorMode = ExportColorMode.GRAYSCALE))
            assertEquals(listOf(1, 8, 1), header(gray).toList())
            assertEquals(0xff363636.toInt(), PsdRasterCodec.read(gray).layers.single { it.name == "Line" }.pixels[0])
            assets.exportPageRaster(page, Uri.fromFile(mono), PageRasterExportOptions(40, 40, format = RasterFileFormat.PSD,
                colorMode = ExportColorMode.MONOCHROME, monochrome = MonochromeOptions(threshold = 60)))
            assertEquals(listOf(1, 1, 0), header(mono).toList())
            val flat = PsdRasterCodec.read(mono).layers.single().pixels
            // Red's luma 54 is under the threshold: ink. The paper stays white.
            assertEquals(Color.BLACK, flat[0]); assertEquals(Color.WHITE, flat[39 * 40 + 39])
        } finally { gray.delete(); mono.delete(); release() }
    }

    @Test fun monochromePngIsOneBitAndPdfIsDeviceGray() {
        val (page, release) = page(32, 32, Color.DKGRAY)
        val png = File(context.cacheDir, "mono-${System.nanoTime()}.png")
        val pdf = File(context.cacheDir, "gray-${System.nanoTime()}.pdf")
        try {
            assets.exportPageRaster(page, Uri.fromFile(png), PageRasterExportOptions(32, 32, colorMode = ExportColorMode.MONOCHROME,
                monochrome = MonochromeOptions(toneLines = 60)))
            val bytes = png.readBytes()
            assertEquals(1, bytes[24].toInt()); assertEquals(0, bytes[25].toInt()) // IHDR bit depth 1, grey
            val bitmap = BitmapFactory.decodeFile(png.path)
            try { assertTrue((0 until 16).all { bitmap.getPixel(it, 4) == Color.BLACK || bitmap.getPixel(it, 4) == Color.WHITE }) } finally { bitmap.recycle() }
            pdf.outputStream().use { assets.exportPdf(InkDocument(title = "Gray", pages = listOf(page)), it, PdfExportOptions(150, ExportColorMode.GRAYSCALE)) }
            val text = String(pdf.readBytes(), Charsets.ISO_8859_1)
            assertTrue(text.contains("/ColorSpace /DeviceGray /BitsPerComponent 8")); assertTrue(!text.contains("/DeviceRGB"))
        } finally { png.delete(); pdf.delete(); release() }
    }

    @Test fun epubHoldsEveryPageAsADecodableImageInReadingOrder() {
        val (first, releaseFirst) = page(300, 400, Color.BLACK)
        val (second, releaseSecond) = page(300, 400, Color.BLUE)
        val comic = ComicSetup(182f, 257f, safe = ComicMargins(10f, 10f, 10f, 10f), binding = ComicBinding.RIGHT)
        val document = InkDocument(title = "Manga", pages = listOf(first, second.copy(id = "second")), comic = comic)
        val file = File(context.cacheDir, "book-${System.nanoTime()}.epub")
        try {
            assets.exportEpub(document, Uri.fromFile(file), EpubExportOptions("Manga", author = "Me", kindle = true, height = 800,
                colorMode = ExportColorMode.GRAYSCALE), "Cover")
            ZipFile(file).use { zip ->
                val names = zip.entries().toList().map { it.name }
                assertEquals("mimetype", names.first())
                assertTrue(names.containsAll(listOf("META-INF/container.xml", "OEBPS/content.opf", "OEBPS/nav.xhtml", "OEBPS/images/p001.jpg", "OEBPS/images/p002.jpg")))
                val image = zip.getInputStream(zip.getEntry("OEBPS/images/p002.jpg")).use(BitmapFactory::decodeStream)
                try { assertEquals(600, image.width); assertEquals(800, image.height) } finally { image.recycle() }
                val opf = zip.getInputStream(zip.getEntry("OEBPS/content.opf")).use { String(it.readBytes()) }
                assertTrue(opf.contains("page-progression-direction=\"rtl\"")); assertTrue(opf.contains("<dc:creator id=\"creator\">Me</dc:creator>"))
            }
        } finally { file.delete(); releaseFirst(); releaseSecond() }
    }
}
