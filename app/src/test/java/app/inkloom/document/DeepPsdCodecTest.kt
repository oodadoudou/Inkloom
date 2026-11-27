package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** PSB (8-byte lengths), 16-bit channels, grayscale and bitmap Photoshop files. */
class DeepPsdCodecTest {
    /** Walks a written file strictly by its declared lengths, as Photoshop reads it. */
    private class Walk(bytes: ByteArray) {
        val input = DataInputStream(bytes.inputStream())
        var position = 0L
        fun int() = input.readInt().also { position += 4 }
        fun short() = input.readShort().toInt().also { position += 2 }
        fun long() = input.readLong().also { position += 8 }
        fun code() = String(ByteArray(4).also { input.readFully(it) }, Charsets.US_ASCII).also { position += 4 }
        fun skip(n: Long) { input.skipNBytes(n); position += n }
    }

    private fun psd(format: PsdFormat, width: Int, height: Int, dpi: Float? = null, block: (PsdStreamWriter) -> Unit, composite: PsdRows): ByteArray {
        val out = ByteArrayOutputStream()
        PsdStreamWriter(width, height, format = format, dpi = dpi).use { psd -> block(psd); psd.finish(out, composite) }
        return out.toByteArray()
    }

    private fun read(bytes: ByteArray): PsdRasterCodec.Image {
        val file = File.createTempFile("deep", ".psd")
        try { file.writeBytes(bytes); return PsdRasterCodec.read(file) } finally { file.delete() }
    }

    private fun unpack(source: ByteArray, size: Int): ByteArray {
        val out = ByteArray(size); var i = 0; var p = 0
        while (i < source.size) { val n = source[i++].toInt()
            if (n >= 0) { source.copyInto(out, p, i, i + n + 1); i += n + 1; p += n + 1 } else if (n >= -127) { out.fill(source[i++], p, p + 1 - n); p += 1 - n }
        }
        assertEquals(size, p); return out
    }

    @Test fun psbUsesEightByteSectionAndChannelLengthsAndFourByteRowCounts() {
        val w = 5; val h = 3
        val bytes = psd(PsdFormat(large = true), w, h, dpi = 600f, block = { psd ->
            psd.add(PsdRasterCodec.Layer("Ink", 0, 0, w, h), { _, row -> row.fill(0xff336699.toInt()) }, null)
        }, composite = PsdRows.Argb8 { _, row -> row.fill(0xff336699.toInt()) })
        val walk = Walk(bytes)
        assertEquals("8BPS", walk.code()); assertEquals(2, walk.short()); walk.skip(6)
        assertEquals(4, walk.short()); assertEquals(h, walk.int()); assertEquals(w, walk.int()); assertEquals(8, walk.short()); assertEquals(3, walk.short())
        assertEquals(0, walk.int()) // colour mode data
        assertEquals(28, walk.int()); assertEquals("8BIM", walk.code()); assertEquals(PsdResolution.ID, walk.short()); walk.skip(2)
        assertEquals(16, walk.int()); assertEquals(600 * 65536, walk.int()); walk.skip(12)
        val section = walk.long(); val sectionStart = walk.position
        val info = walk.long(); val infoStart = walk.position
        assertEquals(-1, walk.short()) // one layer, merged alpha
        walk.skip(16); assertEquals(4, walk.short())
        val channels = List(4) { walk.short() to walk.long() }
        assertEquals(listOf(-1, 0, 1, 2), channels.map { it.first })
        assertEquals("8BIM", walk.code()); assertEquals("norm", walk.code()); walk.skip(4)
        walk.skip(walk.int().toLong()) // extra data
        channels.forEach { (_, length) ->
            assertEquals(1, walk.short())
            val counts = List(h) { walk.int() }
            assertEquals(length, 2L + 4L * h + counts.sum())
            walk.skip(counts.sum().toLong())
        }
        assertEquals(0L, info % 4); walk.skip(infoStart + info - walk.position)
        assertEquals(0, walk.int()) // global layer mask
        assertEquals(sectionStart + section, walk.position)
        assertEquals(1, walk.short())
        val counts = List(4 * h) { walk.int() }
        assertEquals(bytes.size.toLong(), walk.position + counts.sum())
        val image = read(bytes)
        assertEquals(600f, image.dpi); assertArrayEquals(IntArray(w * h) { 0xff336699.toInt() }, image.layers.single().pixels)
    }

    @Test fun psbAllowsSidesPastPsdLimit() {
        val wide = PsdFormat.PSD_MAX_SIDE + 10_000
        assertThrows(IllegalArgumentException::class.java) { PsdStreamWriter(wide, 2).close() }
        val bytes = psd(PsdFormat(large = true), wide, 2, block = { psd ->
            psd.add(PsdRasterCodec.Layer("Strip", 0, wide - 4, 4, 2), { _, row -> row.fill(-1) }, null)
        }, composite = PsdRows.Argb8 { _, row -> row.fill(-1) })
        val walk = Walk(bytes); walk.skip(14); assertEquals(2, walk.int()); assertEquals(wide, walk.int())
        // RLE rows over 30 000 white pixels still count in 4 bytes, compressed to runs.
        assertTrue(bytes.size < 10_000)
    }

    @Test fun sixteenBitLayersGoInAnLr16BlockWithBigEndianSamples() {
        val w = 3; val h = 2
        val bytes = psd(PsdFormat(depth = 16), w, h, block = { psd ->
            psd.addLayer(PsdRasterCodec.Layer("Deep", 0, 0, w, h), PsdRows.Rgba16 { _, row ->
                for (x in 0 until w) { row[x * 4] = 0x1234; row[x * 4 + 1] = 0x5678.toShort(); row[x * 4 + 2] = 0x9abc.toShort(); row[x * 4 + 3] = -1 }
            }, mask = { _, row -> row.fill(0x40) })
        }, composite = PsdRows.Argb8 { _, row -> row.fill(-1) })
        val walk = Walk(bytes)
        walk.skip(22); assertEquals(16, walk.short()); walk.skip(2)
        walk.skip(walk.int().toLong()); walk.skip(walk.int().toLong())
        val section = walk.int(); val sectionStart = walk.position
        assertEquals(0, walk.int()) // empty 8-bit layer info
        assertEquals(0, walk.int()) // global layer mask
        assertEquals("8BIM", walk.code()); assertEquals("Lr16", walk.code())
        val length = walk.int(); assertEquals(0, length % 4)
        assertEquals(sectionStart + section, walk.position + length)
        assertEquals(-1, walk.short()); walk.skip(16); assertEquals(5, walk.short())
        val channels = List(5) { walk.short() to walk.int() }
        assertEquals(listOf(-1, 0, 1, 2, -2), channels.map { it.first })
        walk.skip(12); walk.skip(walk.int().toLong())
        val planes = channels.map { (_, length) ->
            assertEquals(1, walk.short()); val counts = List(h) { walk.short() }
            assertEquals(length, 2 + 2 * h + counts.sum())
            ByteArray(counts.sum()).also { walk.input.readFully(it); walk.position += it.size }.let { unpack(it.copyOf(counts[0]), w * 2) }
        }
        assertArrayEquals(byteArrayOf(0x12, 0x34, 0x12, 0x34, 0x12, 0x34), planes[1])
        assertArrayEquals(byteArrayOf(0x9a.toByte(), 0xbc.toByte(), 0x9a.toByte(), 0xbc.toByte(), 0x9a.toByte(), 0xbc.toByte()), planes[3])
        assertArrayEquals(ByteArray(6) { 0x40 }, planes[4]) // an 8-bit mask value v is v × 257
        val layer = read(bytes).layers.single()
        assertEquals(PsdSamples.to8(0x1234), layer.pixels[0] ushr 16 and 255); assertEquals(PsdSamples.to8(0x5678), layer.pixels[0] ushr 8 and 255)
        assertEquals(PsdSamples.to8(0x9abc), layer.pixels[0] and 255); assertEquals(255, layer.pixels[0] ushr 24)
        assertArrayEquals(ByteArray(w * h) { 0x40 }, layer.mask)
    }

    @Test fun sixteenBitPsbRoundTripsGroupsNamesAndFlags() {
        val w = 40; val h = 30
        val bytes = psd(PsdFormat(large = true, depth = 16), w, h, block = { psd ->
            psd.add(PsdRasterCodec.Layer(PsdRasterCodec.GROUP_DIVIDER, section = 3), null, null)
            psd.add(PsdRasterCodec.Layer("Line", 2, 3, 10, 5, blend = "mul ", opacity = 128, visible = false, clipped = true, locked = true, alphaLock = true),
                { y, row -> row.fill(if (y % 2 == 0) 0xff000000.toInt() else 0x80ffffff.toInt()) }, null)
            psd.add(PsdRasterCodec.Layer("トーン", blend = "pass", section = 1), null, null)
        }, composite = PsdRows.Rgba16 { _, row -> row.fill(-1) })
        val image = read(bytes)
        assertEquals(listOf(PsdRasterCodec.GROUP_DIVIDER, "Line", "トーン"), image.layers.map { it.name })
        val line = image.layers[1]
        assertEquals("mul ", line.blend); assertEquals(128, line.opacity); assertTrue(!line.visible && line.clipped)
        assertTrue(line.locked && line.alphaLock)
        assertEquals(2, line.top); assertEquals(3, line.left)
        assertEquals(0xff000000.toInt(), line.pixels[0]); assertEquals(0x80ffffff.toInt(), line.pixels[10])
        assertEquals(1, image.layers[2].section); assertEquals("pass", image.layers[2].blend)
    }

    @Test fun grayscaleLayersStoreLumaAndAlpha() {
        val bytes = psd(PsdFormat(mode = PsdColorMode.GRAYSCALE), 4, 1, block = { psd ->
            psd.add(PsdRasterCodec.Layer("Grey", 0, 0, 4, 1), { _, row -> row.fill(0x80ff0000.toInt()) }, null)
        }, composite = PsdRows.Argb8 { _, row -> row.fill(0xff00ff00.toInt()) })
        val walk = Walk(bytes); walk.skip(12); assertEquals(2, walk.short()); walk.skip(10); assertEquals(1, walk.short())
        val image = read(bytes)
        // Red's Rec. 709 luma is 54.
        assertEquals(0x80363636.toInt(), image.layers.single().pixels[0])
    }

    @Test fun bitmapFilesAreFlatOneBitBlackOnWhite() {
        val out = ByteArrayOutputStream()
        PsdBitmapWriter.write(out, 10, 2, large = false, dpi = 1200f, directory = null) { y, row ->
            for (x in row.indices) row[x] = if (x < 3 && y == 0) 0xff000000.toInt() else if (x == 9) 0 else -1
        }
        val bytes = out.toByteArray()
        val walk = Walk(bytes); walk.skip(12); assertEquals(1, walk.short()); walk.skip(8)
        assertEquals(1, walk.short()); assertEquals(0, walk.short())
        val image = read(bytes)
        assertEquals(1200f, image.dpi)
        val pixels = image.layers.single().pixels
        assertEquals(0xff000000.toInt(), pixels[0]); assertEquals(0xff000000.toInt(), pixels[2]); assertEquals(-1, pixels[3])
        assertEquals(-1, pixels[9]); assertEquals(-1, pixels[10])
        assertThrows(IllegalArgumentException::class.java) { PsdStreamWriter(4, 4, format = PsdFormat(depth = 1, mode = PsdColorMode.BITMAP)) }
    }

    @Test fun psdRefusesOverTwoGigabytesButPsbWritesLengthsBeyond() {
        val out = ByteArrayOutputStream()
        val wide = PsdFormat(large = true)
        wide.writeLength(java.io.DataOutputStream(out), 3_000_000_000L)
        assertEquals(8, out.size())
        assertThrows(IllegalArgumentException::class.java) { PsdFormat().writeLength(java.io.DataOutputStream(ByteArrayOutputStream()), 3_000_000_000L) }
    }

    @Test fun exportLayoutFollowsFormatColourAndDepth() {
        assertEquals(PsdFormat(true, 16, PsdColorMode.RGB), PsdFormat.of(RasterFileFormat.PSB, ExportColorMode.COLOR, deep = true))
        assertEquals(PsdFormat(false, 8, PsdColorMode.GRAYSCALE), PsdFormat.of(RasterFileFormat.PSD, ExportColorMode.GRAYSCALE, deep = false))
        assertEquals(PsdFormat(false, 1, PsdColorMode.BITMAP), PsdFormat.of(RasterFileFormat.PSD, ExportColorMode.MONOCHROME, deep = true))
    }
}
