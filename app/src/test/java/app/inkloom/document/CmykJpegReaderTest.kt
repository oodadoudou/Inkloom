package app.inkloom.document

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A CMYK JPEG opens with its own inks, black kept apart from C, M and Y, and with its embedded profile. */
class CmykJpegReaderTest {
    @Test fun aCmykJpegOpensWithItsInksAndProfile() {
        val profile = ByteArray(700) { (it * 7).toByte() }
        // Paper, full black alone, full cyan, and a rich black (cyan under black).
        val inks = listOf(intArrayOf(0, 0, 0, 0), intArrayOf(0, 0, 0, 255), intArrayOf(255, 0, 0, 0), intArrayOf(160, 0, 0, 255))
        val bytes = ByteArrayOutputStream().also { out ->
            CmykJpegWriter.write(out, 64, 16, 95, 300f, profile) { _, row ->
                for (x in 0 until 64) inks[x / 16].forEachIndexed { c, v -> row[x * 4 + c] = v.toByte() }
            }
        }.toByteArray()
        assertTrue(CmykJpegReader.isFourComponent(bytes))
        val image = requireNotNull(CmykJpegReader.read(bytes))
        assertEquals(64, image.width); assertEquals(16, image.height)
        assertArrayEquals(profile, image.profile)
        for (block in 0 until 4) {
            val i = (8 * 64 + block * 16 + 8) * 4
            val read = IntArray(4) { image.inks[i + it].toInt() and 255 }
            inks[block].forEachIndexed { c, v -> assertEquals("block $block ink $c", v.toFloat(), read[c].toFloat(), 6f) }
        }
    }
}
