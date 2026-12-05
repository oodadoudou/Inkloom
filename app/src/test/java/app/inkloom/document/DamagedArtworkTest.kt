package app.inkloom.document

import app.inkloom.pixel.AsepriteReader
import app.inkloom.pixel.AsepriteWriter
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A cut-off file must fail with words the import dialog can show, not an empty or technical message. */
class DamagedArtworkTest {
    private fun unclearFailures(good: ByteArray, read: (File) -> Unit): List<String> = (1 until 40).map { good.size * it / 40 }.distinct().mapNotNull { cut ->
        val file = File.createTempFile("damaged", ".bin").apply { writeBytes(good.copyOf(cut)) }
        try {
            read(file); null
        } catch (failure: Exception) {
            val message = failure.message.orEmpty()
            val clear = message.contains("truncated or damaged") || message.startsWith("Truncated") || message.startsWith("Not an")
            if (clear) null else "cut at $cut: ${failure.javaClass.simpleName}: $message"
        } finally { file.delete() }
    }

    @Test fun aCutOffPhotoshopFileSaysItIsDamaged() {
        val psd = ByteArrayOutputStream().also { PsdRasterCodec.write(it, 40, 30, listOf(PsdRasterCodec.Layer("x", width = 20, height = 10, pixels = IntArray(200) { -1 }))) { _, row -> row.fill(-1) } }
        assertEquals(emptyList<String>(), unclearFailures(psd.toByteArray()) { PsdRasterCodec.read(it) })
    }

    @Test fun aCutOffTiffSaysItIsDamaged() {
        val tiff = ByteArrayOutputStream().also { TiffRasterCodec.write(it, 40, 30, 144f) { _, row -> row.fill(-1) } }
        assertEquals(emptyList<String>(), unclearFailures(tiff.toByteArray()) { TiffRasterCodec.read(it) })
    }

    @Test fun aCutOffAsepriteFileSaysItIsDamaged() {
        val ase = ByteArrayOutputStream().also { AsepriteWriter.write(it, 16, 16, listOf("a"), listOf(AsepriteWriter.Frame(100, listOf(IntArray(256) { -1 })))) }
        assertEquals(emptyList<String>(), unclearFailures(ase.toByteArray()) { AsepriteReader.read(it.readBytes()) })
    }

    @Test fun aPhotoshopFileCutInsideItsMergedImageOpensItsLayersAndSaysSo() {
        val layer = PsdRasterCodec.Layer("x", width = 20, height = 10, pixels = IntArray(200) { -0xff0100 })
        val psd = ByteArrayOutputStream().also { PsdRasterCodec.write(it, 40, 30, listOf(layer)) { y, row -> for (x in row.indices) row[x] = -0x1000000 or (x * 6 shl 8) or y * 8 } }.toByteArray()
        fun open(bytes: ByteArray) = File.createTempFile("merged", ".psd").let { file ->
            try { file.writeBytes(bytes); PsdRasterCodec.read(file) } finally { file.delete() }
        }
        assertEquals(null, open(psd).warning)
        val cut = open(psd.copyOf(psd.size - 8))
        assertEquals(layer.pixels.toList(), cut.layers.single().pixels.toList())
        assertTrue(cut.warning?.english.orEmpty().contains("truncated"))
    }
}
