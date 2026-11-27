package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.util.zip.InflaterInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Grey and 1-bit encodings of flat output, the threshold and halftone tones. */
class MonochromeOutputTest {
    @Test fun thresholdDecidesInk() {
        val mid = 0xff707070.toInt() // luma 112
        assertEquals(0xff000000.toInt(), ExportColorConversion.convert(mid, ExportColorMode.MONOCHROME))
        assertEquals(-1, ExportColorConversion.convert(mid, ExportColorMode.MONOCHROME, threshold = 100))
        val row = intArrayOf(mid, mid)
        ExportColorConversion.applyTo(row, 0, ExportColorMode.MONOCHROME, MonochromeOptions(threshold = 100), 300f)
        assertArrayEquals(intArrayOf(-1, -1), row)
    }

    @Test fun halftoneCoverageMatchesTheShade() {
        val screen = HalftoneScreen(pitch = 10f, angle = 45f)
        listOf(0f, .1f, .3f, .5f, .7f, .9f, 1f).forEach { shade ->
            var ink = 0; val size = 200
            for (y in 0 until size) for (x in 0 until size) if (screen.inked(x, y, shade)) ink++
            assertEquals("shade $shade", shade, ink / (size * size).toFloat(), .03f)
        }
    }

    @Test fun toneOutputIsOneBitDotsAndKeepsSolidBlack() {
        val grey = 0xff808080.toInt()
        val row = IntArray(600) { if (it < 100) 0xff000000.toInt() else grey }
        ExportColorConversion.applyTo(row, 7, ExportColorMode.MONOCHROME, MonochromeOptions(toneLines = 60), 600f)
        assertTrue(row.all { it == -1 || it == 0xff000000.toInt() })
        assertTrue(row.take(100).all { it == 0xff000000.toInt() })
        // A mid grey is about half ink along a row of dots, not all black or all white.
        val ink = row.drop(100).count { it == 0xff000000.toInt() }
        assertTrue(ink in 100..400)
    }

    @Test fun channelsFollowModeAndPaper() {
        assertEquals(ExportChannels.RGBA, ExportChannels.of(ExportColorMode.COLOR, true))
        assertEquals(ExportChannels.GRAY, ExportChannels.of(ExportColorMode.GRAYSCALE, true))
        assertEquals(ExportChannels.GRAY_ALPHA, ExportChannels.of(ExportColorMode.GRAYSCALE, false))
        assertEquals(ExportChannels.BILEVEL, ExportChannels.of(ExportColorMode.MONOCHROME, true))
        assertEquals(ExportChannels.GRAY_ALPHA, ExportChannels.of(ExportColorMode.MONOCHROME, false))
    }

    /** The IHDR bit depth and colour type, and the inflated scanlines. */
    private fun png(channels: ExportChannels, width: Int, height: Int, row: (Int, IntArray) -> Unit): Triple<Int, Int, ByteArray> {
        val out = ByteArrayOutputStream()
        StreamingPng.write(out, width, height, 300f, channels = channels, row = row)
        val input = DataInputStream(out.toByteArray().inputStream()); input.skipNBytes(8)
        var depth = 0; var type = 0; val idat = ByteArrayOutputStream()
        while (true) {
            val length = input.readInt(); val name = String(ByteArray(4).also(input::readFully), Charsets.US_ASCII)
            val data = ByteArray(length).also(input::readFully); input.readInt()
            when (name) { "IHDR" -> { depth = data[8].toInt(); type = data[9].toInt() }; "IDAT" -> idat.write(data); "IEND" -> break }
        }
        return Triple(depth, type, InflaterInputStream(idat.toByteArray().inputStream()).readAllBytes())
    }

    @Test fun pngWritesGreyAndOneBit() {
        val (depth, type, data) = png(ExportChannels.BILEVEL, 10, 1) { _, row -> row.fill(-1); row[0] = 0xff000000.toInt(); row[9] = 0 }
        assertEquals(1, depth); assertEquals(0, type)
        // Filter byte, then 1 is white: black first pixel, transparent last pixel prints white.
        assertArrayEquals(byteArrayOf(0, 0x7f, 0xc0.toByte()), data)
        val (greyDepth, greyType, grey) = png(ExportChannels.GRAY_ALPHA, 2, 1) { _, row -> row[0] = 0x80363636.toInt(); row[1] = -1 }
        assertEquals(8, greyDepth); assertEquals(4, greyType)
        assertArrayEquals(byteArrayOf(0, 0x36, 0x80.toByte(), -1, -1), grey)
        assertEquals(0, png(ExportChannels.GRAY, 1, 1) { _, row -> row[0] = 0 }.second)
    }

    @Test fun tiffWritesGreyAndBilevelThatReadBack() {
        val file = File.createTempFile("mono", ".tif")
        try {
            file.outputStream().use { TiffRasterCodec.write(it, 9, 2, 600f, ExportChannels.BILEVEL) { y, row -> row.fill(if (y == 0) 0xff000000.toInt() else -1); row[8] = -1 } }
            assertEquals(8 + 2 + 12 * 12 + 4 + 16 + 4, file.length().toInt())
            val image = TiffRasterCodec.read(file).single()
            assertEquals(600f, image.dpi, .01f)
            assertEquals(0xff000000.toInt(), image.pixels[0]); assertEquals(-1, image.pixels[8]); assertEquals(-1, image.pixels[9])
            file.outputStream().use { TiffRasterCodec.write(it, 2, 1, 300f, ExportChannels.GRAY_ALPHA) { _, row -> row[0] = 0x80363636.toInt(); row[1] = -1 } }
            val grey = TiffRasterCodec.read(file).single()
            assertEquals(0x80363636.toInt(), grey.pixels[0]); assertEquals(-1, grey.pixels[1])
            file.outputStream().use { TiffRasterCodec.write(it, 1, 1, 300f, ExportChannels.GRAY) { _, row -> row[0] = 0 } }
            assertEquals(-1, TiffRasterCodec.read(file).single().pixels[0]) // transparent flattens to white
        } finally { file.delete() }
    }

    @Test fun pdfImagesAreDeviceGrayAtOneOrEightBits() {
        val out = ByteArrayOutputStream()
        val pdf = PrintPdfWriter(out)
        pdf.page(72, 72, 16, 2, emptyList(), ExportChannels.BILEVEL) { y, row -> row.fill(if (y == 0) 0xff000000.toInt() else -1) }
        pdf.page(72, 72, 4, 1, emptyList(), ExportChannels.GRAY) { _, row -> row.fill(0xff363636.toInt()) }
        pdf.finish()
        val text = String(out.toByteArray(), Charsets.ISO_8859_1)
        assertTrue(text.contains("/Width 16 /Height 2 /ColorSpace /DeviceGray /BitsPerComponent 1"))
        assertTrue(text.contains("/Width 4 /Height 1 /ColorSpace /DeviceGray /BitsPerComponent 8"))
        assertFalse(text.contains("/DeviceRGB"))
        val start = text.indexOf("stream\n", text.indexOf("/BitsPerComponent 1")) + 7
        val decoded = InflaterInputStream(out.toByteArray().copyOfRange(start, out.size()).inputStream()).readNBytes(4)
        assertArrayEquals(byteArrayOf(0, 0, -1, -1), decoded)
    }

    @Test fun monochromeOptionsRejectOutOfRangeSettings() {
        assertTrue(runCatching { MonochromeOptions(threshold = 0) }.isFailure)
        assertTrue(runCatching { MonochromeOptions(toneLines = 5) }.isFailure)
        assertTrue(MonochromeOptions.TONE_CHOICES.filterNotNull().all { it in MonochromeOptions.TONE_LINES })
    }
}
