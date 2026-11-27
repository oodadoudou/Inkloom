package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.InflaterInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintCodecTest {
    private fun unpack(source: ByteArray, size: Int): ByteArray {
        val out = ByteArray(size); var i = 0; var p = 0
        while (i < source.size) { val n = source[i++].toInt()
            if (n >= 0) { source.copyInto(out, p, i, i + n + 1); i += n + 1; p += n + 1 } else if (n >= -127) { out.fill(source[i++], p, p + 1 - n); p += 1 - n }
        }
        assertEquals(size, p); return out
    }

    @Test fun packBitsRoundTripsRunsAndLiteralsWithinItsBound() {
        val cases = listOf(ByteArray(0), byteArrayOf(7), ByteArray(300) { 9 }, ByteArray(1000) { (it * 31).toByte() },
            ByteArray(513) { if (it % 3 == 0) 1 else 2 }, ByteArray(200) { if (it % 2 == 0) (it / 2).toByte() else (it / 2).toByte() })
        cases.forEach { source ->
            val target = ByteArray(PackBits.maxEncodedSize(source.size))
            val n = PackBits.encode(source, source.size, target)
            assertTrue(n <= PackBits.maxEncodedSize(source.size))
            assertArrayEquals(source, unpack(target.copyOf(n), source.size))
        }
        val flat = ByteArray(PackBits.maxEncodedSize(8192)); assertEquals(128, PackBits.encode(ByteArray(8192), 8192, flat))
    }

    @Test fun streamedPsdRoundTripsLayersMasksAndGroups() {
        val file = File.createTempFile("psd-stream", ".psd")
        try {
            val w = 300; val h = 200
            val pixels = IntArray(w * h) { i -> if (i % 7 == 0) 0x80ff8000.toInt() else 0xff102030.toInt() }
            val mask = ByteArray(w * h) { (it % 256).toByte() }
            val layers = listOf(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3),
                PsdRasterCodec.Layer("Ink", top = 0, left = 0, width = w, height = h, blend = "mul ", pixels = pixels, mask = mask),
                PsdRasterCodec.Layer("组", blend = "pass", section = 1))
            file.outputStream().use { PsdRasterCodec.write(it, w, h, layers) { y, row -> row.fill(-1 - y) } }
            val image = PsdRasterCodec.read(file)
            assertEquals(3, image.layers.size); assertEquals("组", image.layers[2].name)
            assertArrayEquals(pixels, image.layers[1].pixels); assertArrayEquals(mask, image.layers[1].mask)
            // Runs compress below the 300 KB of raw layer and mask channels.
            assertTrue(file.length() < 300_000)
        } finally { file.delete() }
    }

    @Test fun streamedPsdKeepsOnlyRowsInMemoryAndCleansUp() {
        val directory = File.createTempFile("psd-dir", "").also { it.delete(); it.mkdirs() }
        try {
            val w = 4961; val h = 7016 // A4 at 600 dpi, about 35 MP
            val out = ByteArrayOutputStream()
            PsdStreamWriter(w, h, directory).use { psd ->
                psd.add(PsdRasterCodec.Layer("Paper", 0, 0, w, h), { _, row -> row.fill(-1) }, null)
                psd.add(PsdRasterCodec.Layer("Line", 100, 100, 50, 10), { y, row -> row.fill(if (y % 2 == 0) 0xff000000.toInt() else 0) }, null)
                psd.finish(out) { _, row -> row.fill(-1) }
            }
            assertTrue(directory.listFiles().isNullOrEmpty())
            assertTrue(out.size() < 6_000_000) // raw channels would be about 280 MB
            val file = File(directory, "a4.psd"); file.writeBytes(out.toByteArray())
            val image = PsdRasterCodec.read(file)
            assertEquals(w, image.width); assertEquals(2, image.layers.size)
            assertEquals(-1, image.layers[0].pixels[w * h - 1]); assertEquals(0xff000000.toInt(), image.layers[1].pixels[0])
        } finally { directory.deleteRecursively() }
    }

    @Test fun printPdfHasValidCrossReferencesSizedPagesAndUnicodeText() {
        val out = ByteArrayOutputStream()
        val pdf = PrintPdfWriter(out)
        pdf.page(595, 842, 40, 60, listOf(PrintPdfWriter.TextRun("Inkloom 漫画 😀", .1f, .1f, .8f, .2f))) { y, row -> row.fill(if (y < 30) 0xff000000.toInt() else 0) }
        pdf.page(384, 543, 16, 16, emptyList()) { _, row -> row.fill(0x80ff0000.toInt()) }
        pdf.finish()
        val bytes = out.toByteArray(); val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("%PDF-1.4")); assertTrue(text.endsWith("%%EOF\n"))
        assertTrue(text.contains("/MediaBox [0 0 595 842]")); assertTrue(text.contains("/MediaBox [0 0 384 543]"))
        assertTrue(text.contains("/Count 2"))
        val xref = text.substringAfterLast("startxref\n").substringBefore('\n').toInt()
        assertTrue(text.startsWith("xref\n", xref))
        val entries = text.substring(xref).lines().drop(3).takeWhile { it.endsWith(" n ") }
        entries.forEachIndexed { index, line -> assertTrue("object ${index + 1}", text.startsWith("${index + 1} 0 obj", line.take(10).toInt())) }
        // The CJK and emoji characters map back to Unicode through the Type 3 font's CMap.
        assertTrue(text.contains("<6F2B>")); assertTrue(text.contains("<D83DDE00>"))
        // The first image decodes to black then white rows, composited over white.
        val stream = text.indexOf("/Subtype /Image")
        val start = text.indexOf("stream\n", stream) + 7
        val decoded = InflaterInputStream(bytes.copyOfRange(start, bytes.size).inputStream()).readNBytes(40 * 60 * 3)
        assertEquals(0, decoded[0].toInt()); assertEquals(-1, decoded[40 * 3 * 59].toInt())
    }

    @Test fun searchableTextSplitsFontsEvery255Characters() {
        val text = String(CharArray(600) { (0x4E00 + it).toChar() })
        val fonts = SearchableText.fonts(listOf(PrintPdfWriter.TextRun(text, 0f, 0f, 1f, .1f)))
        assertEquals(listOf(255, 255, 90), fonts.map { it.codePoints.size })
        assertEquals(1, fonts[1].codeOf(0x4E00 + 255))
        assertTrue(SearchableText.toUnicode(fonts[2]).contains("<5A> <5057>"))
    }
}
