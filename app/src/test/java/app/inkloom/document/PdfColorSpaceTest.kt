package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.util.zip.InflaterInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A PDF's pixels and its colour space agree: profiled pages carry their profile, plain ones are sRGB. */
class PdfColorSpaceTest {
    private val profile = ByteArray(600) { (it * 7).toByte() }

    private fun pdf(rgbProfile: ByteArray?, pages: Int = 1): String = ByteArrayOutputStream().also { out ->
        val writer = PrintPdfWriter(out)
        repeat(pages) { writer.page(100, 100, 8, 8, emptyList(), rgbProfile = rgbProfile) { _, row -> row.fill(0xFF2080C0.toInt()) } }
        writer.finish()
    }.toByteArray().toString(Charsets.ISO_8859_1)

    @Test fun aProfiledPagesImageIsInItsProfile() {
        val text = pdf(profile)
        val reference = Regex("/ColorSpace \\[/ICCBased (\\d+) 0 R]").find(text)
        assertTrue("the image names its ICC profile", reference != null)
        assertFalse(text.contains("/ColorSpace /DeviceRGB"))
        val id = reference!!.groupValues[1]
        val header = text.indexOf("\n$id 0 obj\n")
        assertTrue(text.substring(header, header + 120).contains("/N 3"))
        val start = text.indexOf("stream\n", header) + "stream\n".length
        val end = text.indexOf("\nendstream", start)
        val packed = text.substring(start, end).toByteArray(Charsets.ISO_8859_1)
        assertArrayEquals(profile, InflaterInputStream(packed.inputStream()).readBytes())
    }

    @Test fun pagesSharingAProfileWriteItOnce() {
        val text = pdf(profile, pages = 3)
        assertTrue(Regex("/ICCBased (\\d+) 0 R").findAll(text).map { it.groupValues[1] }.toSet().size == 1)
    }

    @Test fun aPlainPageStaysSrgb() {
        val text = pdf(null)
        assertTrue(text.contains("/ColorSpace /DeviceRGB"))
        assertFalse(text.contains("ICCBased"))
    }
}
