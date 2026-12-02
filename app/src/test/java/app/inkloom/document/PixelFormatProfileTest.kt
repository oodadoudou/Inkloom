package app.inkloom.document

import app.inkloom.pixel.AsepriteWriter
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Aseprite and Tiled exports say which profile their colours are in, as the other formats now do. */
class PixelFormatProfileTest {
    private val profile = ByteArray(300) { (it * 13).toByte() }

    /** The first frame's colour profile chunk: its type and, for an ICC profile, the profile. */
    private fun asepriteProfile(bytes: ByteArray): Pair<Int, ByteArray?> {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var at = 128 + 16
        val frameEnd = 128 + buffer.getInt(128)
        while (at < frameEnd) {
            val size = buffer.getInt(at); val type = buffer.getShort(at + 4).toInt() and 0xFFFF
            if (type == 0x2007) {
                val kind = buffer.getShort(at + 6).toInt()
                val icc = if (kind == 2) bytes.copyOfRange(at + 6 + 16 + 4, at + 6 + 16 + 4 + buffer.getInt(at + 6 + 16)) else null
                return kind to icc
            }
            at += size
        }
        error("No colour profile chunk")
    }

    @Test fun anAsepriteFileCarriesItsLayersProfileOrSaysSrgb() {
        fun write(p: ByteArray?) = ByteArrayOutputStream().also {
            AsepriteWriter.write(it, 2, 2, listOf("A"), listOf(AsepriteWriter.Frame(100, listOf(IntArray(4) { -1 }))), profile = p)
        }.toByteArray()
        val (kind, icc) = asepriteProfile(write(profile))
        assertEquals(2, kind); assertArrayEquals(profile, icc)
        assertEquals(1, asepriteProfile(write(null)).first)
    }

    @Test fun aPngTilesetCarriesTheProfile() {
        fun chunk(out: DataOutputStream, type: String, data: ByteArray) {
            out.writeInt(data.size); out.writeBytes(type); out.write(data)
            out.writeInt(CRC32().apply { update(type.toByteArray()); update(data) }.value.toInt())
        }
        val png = ByteArrayOutputStream().also { raw -> DataOutputStream(raw).use { out ->
            out.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
            chunk(out, "IHDR", ByteBuffer.allocate(13).putInt(1).putInt(1).put(8).put(6).put(0).put(0).put(0).array())
            chunk(out, "IEND", ByteArray(0))
        } }.toByteArray()
        assertNull(PngIcc.read(png))
        val embedded = PngIcc.embed(png, profile)
        assertArrayEquals(profile, PngIcc.read(embedded))
        // The profile sits right after the header, as PNG requires.
        assertEquals("iCCP", String(embedded, 8 + 25 + 4, 4, Charsets.ISO_8859_1))
    }

    @Test fun aCmykWorkingProfileFromNewIsPreviewedAndUsedForCmykExport() {
        val made = WorkSettings.applied(DocumentKinds.picture("W", DocumentKind.CANVAS, 100, 100, PaperColorCatalog.WHITE),
            NewWorkOptions(cmykProfilePath = "/profiles/coated.icc"))
        val colors = made.pages.single().colorManagement
        assertEquals("/profiles/coated.icc", colors.cmykProfile)
        assertEquals("/profiles/coated.icc", colors.proofProfile)
        assertEquals(true, colors.softProof)
    }
}
