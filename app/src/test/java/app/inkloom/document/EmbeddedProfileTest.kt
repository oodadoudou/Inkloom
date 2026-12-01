package app.inkloom.document

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exported JPEG and TIFF files carry the profile their colours are in. */
class EmbeddedProfileTest {
    private fun jpeg(vararg segments: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        segments.forEach { write(it) }
        write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0, 4, 1, 2, 9, 9, 9, 0xFF.toByte(), 0xD9.toByte()))
    }.toByteArray()

    private fun app0() = byteArrayOf(0xFF.toByte(), 0xE0.toByte(), 0, 7) + "JFIF\u0000".toByteArray(Charsets.ISO_8859_1)

    @Test fun aJpegCarriesItsProfileEvenWhenItNeedsSeveralSegments() {
        val profile = ByteArray(150_000) { (it % 251).toByte() }
        val plain = jpeg(app0())
        val embedded = JpegIcc.embed(plain, profile)
        assertArrayEquals(profile, JpegIcc.read(embedded))
        // The picture after the profile is unchanged.
        assertArrayEquals(plain.copyOfRange(2, plain.size), embedded.copyOfRange(embedded.size - (plain.size - 2), embedded.size))
        assertNull(JpegIcc.read(plain))
    }

    @Test fun embeddingAgainReplacesTheOldProfile() {
        val once = JpegIcc.embed(jpeg(app0()), ByteArray(300) { 1 })
        val twice = JpegIcc.embed(once, ByteArray(200) { 2 })
        assertArrayEquals(ByteArray(200) { 2 }, JpegIcc.read(twice))
    }

    @Test fun aTiffCarriesItsProfileAndStillReads() {
        val profile = ByteArray(301) { (it * 3).toByte() }
        val bytes = ByteArrayOutputStream().also { out ->
            TiffRasterCodec.write(out, 3, 2, 300f, ExportChannels.RGBA, profile) { _, row -> row.fill(0xFF336699.toInt()) }
        }.toByteArray()
        val file = java.io.File.createTempFile("profile", ".tif").apply { writeBytes(bytes); deleteOnExit() }
        val image = TiffRasterCodec.read(file).single()
        assertEquals(3, image.width); assertEquals(0xFF336699.toInt(), image.pixels[5])
        val text = bytes
        // Tag 34675 (0x8773) points at the profile bytes.
        val ifd = 8; val count = ((text[ifd].toInt() and 255) shl 8) or (text[ifd + 1].toInt() and 255)
        val entry = (0 until count).map { ifd + 2 + it * 12 }.first { ((text[it].toInt() and 255) shl 8 or (text[it + 1].toInt() and 255)) == 34675 }
        fun int(at: Int) = (0..3).fold(0) { v, i -> (v shl 8) or (text[at + i].toInt() and 255) }
        assertEquals(profile.size, int(entry + 4))
        assertArrayEquals(profile, text.copyOfRange(int(entry + 8), int(entry + 8) + profile.size))
        assertTrue(int(entry + 8) % 2 == 0)
    }
}
