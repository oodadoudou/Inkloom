package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** CMYK output as CSP writes it, and Auto detect's choice of colour depth. */
class CmykExportTest {
    private val profile = ByteArray(500) { (it * 11).toByte() }

    @Test fun aCmykPsdOpensBackWithTheSameInksAndProfile() {
        val inks = byteArrayOf(0, 0, 0, 0, -1, 0, 0, 0, 0, -1, 0, 0, 0, 0, 0, -1)
        val bytes = ByteArrayOutputStream().also { out ->
            PsdCmykWriter.write(out, 2, 2, large = false, dpi = 350f, profile = profile, directory = null) { y, row -> inks.copyInto(row, 0, y * 8, y * 8 + 8) }
        }.toByteArray()
        val file = File.createTempFile("cmyk", ".psd").apply { writeBytes(bytes); deleteOnExit() }
        val image = PsdRasterCodec.read(file)
        assertArrayEquals(inks, image.cmyk)
        assertArrayEquals(profile, image.profile)
        assertEquals(350f, image.dpi, .01f)
    }

    @Test fun aCmykJpegIsFourChannelsWithAdobeMarkerAndProfile() {
        val bytes = ByteArrayOutputStream().also { out ->
            CmykJpegWriter.write(out, 17, 9, 90, 300f, profile) { _, row -> for (x in 0 until 17) { row[x * 4] = 40; row[x * 4 + 3] = 100 } }
        }.toByteArray()
        assertArrayEquals(profile, JpegIcc.read(bytes))
        val text = bytes.toString(Charsets.ISO_8859_1)
        val sof = text.indexOf("ÿÀ")
        assertEquals(4, bytes[sof + 9].toInt())
        assertEquals(9, (bytes[sof + 5].toInt() and 255) shl 8 or (bytes[sof + 6].toInt() and 255))
        assertEquals(17, (bytes[sof + 7].toInt() and 255) shl 8 or (bytes[sof + 8].toInt() and 255))
        assertEquals(true, text.contains("Adobe"))
        assertEquals(0xD9, bytes.last().toInt() and 255)
    }

    @Test fun autoDetectFollowsTheLayersExpressionColours() {
        fun page(vararg modes: LayerExpressionMode?) = InkPage(layers = listOf(InkLayer(LayerIds.BACKGROUND, "Paper", LayerRole.BACKGROUND)) +
            modes.mapIndexed { i, mode -> InkLayer(name = "L$i", role = LayerRole.INK, expressionColor = mode?.let { LayerExpressionColor(it) }) })
        assertEquals(ExportColorMode.MONOCHROME, ExportColorMode.auto(page(LayerExpressionMode.MONOCHROME, LayerExpressionMode.MONOCHROME)))
        assertEquals(ExportColorMode.GRAYSCALE, ExportColorMode.auto(page(LayerExpressionMode.GRAY, LayerExpressionMode.MONOCHROME)))
        assertEquals(ExportColorMode.COLOR, ExportColorMode.auto(page(LayerExpressionMode.GRAY, null)))
    }
}
