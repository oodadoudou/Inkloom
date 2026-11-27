package app.inkloom.document

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintExportTest {
    @Test fun dpiComesFromThePagesOwnResolution() {
        // An imported A4 PDF page: 595 × 842 pt at 72 dpi.
        val a4 = PrintResolution.of(595f, 842f, 72f, 300)
        assertEquals(2479, a4.width); assertEquals(3508, a4.height)
        assertEquals(595, a4.widthPoints); assertEquals(842, a4.heightPoints)
        // A default 1600 × 2263 notebook page at 300 dpi keeps its pixels at 300 and doubles at 600.
        assertEquals(1600, PrintResolution.of(1600f, 2263f, 300f, 300).width)
        val double = PrintResolution.of(1600f, 2263f, 300f, 600)
        assertEquals(3200, double.width); assertEquals(4526, double.height); assertEquals(384, double.widthPoints)
        assertEquals(800, PrintResolution.of(1600f, 2263f, 300f, 150).width)
    }

    @Test fun oversizedPagesShrinkWithinTheBudgetAndKeepTheirPaperSize() {
        val size = PrintResolution.of(595f, 842f, 72f, 1200)
        assertTrue(size.width <= PrintResolution.MAX_SIDE && size.height <= PrintResolution.MAX_SIDE)
        assertTrue(size.width.toLong() * size.height <= PrintResolution.MAX_PIXELS)
        assertEquals(595f / 842f, size.width.toFloat() / size.height, .002f)
        assertEquals(842, size.heightPoints)
    }

    @Test fun pixelArtScalesByWholeNumbers() {
        val size = PrintResolution.of(64f, 32f, 72f, 300, pixelArt = true)
        assertEquals(256, size.width); assertEquals(128, size.height)
        assertEquals(64, PrintResolution.of(64f, 32f, 72f, 36, pixelArt = true).width)
    }

    @Test fun invalidPageDpiFallsBack() {
        assertEquals(1600, PrintResolution.of(1600f, 2263f, 0f, 300).width)
        assertTrue(runCatching { PdfExportOptions(dpi = 10) }.isFailure)
    }

    @Test fun stripsStayNearTheirPixelBudget() {
        assertEquals(1690, PrintResolution.stripRows(4961, 7016))
        assertEquals(100, PrintResolution.stripRows(800, 100))
    }

    @Test fun grayscaleKeepsAlphaAndUsesLuma() {
        assertEquals(0x80363636.toInt(), ExportColorConversion.convert(0x80ff0000.toInt(), ExportColorMode.GRAYSCALE))
        assertEquals(-1, ExportColorConversion.convert(-1, ExportColorMode.GRAYSCALE))
        assertEquals(0x12345678, ExportColorConversion.convert(0x12345678, ExportColorMode.COLOR))
    }

    @Test fun monochromeThresholdsLumaAndAlphaAtHalf() {
        val black = 0xff000000.toInt()
        assertEquals(black, ExportColorConversion.convert(0xff7f7f7f.toInt(), ExportColorMode.MONOCHROME))
        assertEquals(-1, ExportColorConversion.convert(0xff808080.toInt(), ExportColorMode.MONOCHROME))
        assertEquals(black, ExportColorConversion.convert(0x80ff0000.toInt(), ExportColorMode.MONOCHROME))
        assertEquals(0, ExportColorConversion.convert(0x7fffffff, ExportColorMode.MONOCHROME))
        val row = intArrayOf(0xff202020.toInt(), 0xffe0e0e0.toInt(), 0x00ffffff)
        ExportColorConversion.applyTo(row, ExportColorMode.MONOCHROME)
        assertArrayEquals(intArrayOf(black, -1, 0), row)
    }

    @Test fun batchZipNamesPagesInOrder() {
        assertEquals("001.png", PageBatchExport.entryName(0, 12, "png"))
        assertEquals("012.tif", PageBatchExport.entryName(11, 12, "tif"))
        assertEquals("0007.jpg", PageBatchExport.entryName(6, 1200, "jpg"))
    }

    @Test fun batchWritesEveryPageThroughThePerPageExport() {
        val directory = createTempDir()
        try {
            val pages = List(3) { InkPage(title = "P$it") }
            val seen = mutableListOf<PageRasterExportOptions>()
            val output = ByteArrayOutputStream()
            PageBatchExport(directory) { page, file, options -> seen += options; file.writeText(page.title) }
                .write(InkDocument(title = "Comic", pages = pages), output, PageRasterExportOptions(10, 20, format = RasterFileFormat.TIFF, colorMode = ExportColorMode.MONOCHROME))
            val entries = mutableMapOf<String, String>()
            ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
                while (true) { val entry = zip.nextEntry ?: break; entries[entry.name] = zip.readBytes().decodeToString() }
            }
            assertEquals(mapOf("001.tif" to "P0", "002.tif" to "P1", "003.tif" to "P2"), entries)
            // Each page keeps its own size; the colour mode and format pass through.
            assertTrue(seen.all { it.width == null && it.height == null && it.colorMode == ExportColorMode.MONOCHROME })
            assertTrue(directory.listFiles().isNullOrEmpty())
        } finally { directory.deleteRecursively() }
    }

    @Test fun batchNamesTheFailingPageAndRejectsLayeredFormats() {
        val directory = createTempDir()
        try {
            val document = InkDocument(title = "Comic", pages = List(2) { InkPage() })
            val failure = runCatching {
                PageBatchExport(directory) { page, file, _ -> if (page == document.pages[1]) error("boom") else file.writeText("ok") }
                    .write(document, ByteArrayOutputStream(), PageRasterExportOptions())
            }.exceptionOrNull()
            assertEquals("Page 2: boom", failure?.message)
            assertTrue(runCatching { PageBatchExport(directory) { _, _, _ -> }.write(document, ByteArrayOutputStream(), PageRasterExportOptions(format = RasterFileFormat.LAYERED_PNG)) }.isFailure)
            assertTrue(directory.listFiles().isNullOrEmpty())
        } finally { directory.deleteRecursively() }
    }

    private fun createTempDir(): File = File.createTempFile("print-export", "").also { it.delete(); it.mkdirs() }
}
