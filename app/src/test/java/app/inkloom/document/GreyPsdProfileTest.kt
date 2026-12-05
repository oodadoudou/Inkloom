package app.inkloom.document

import app.inkloom.color.PageColorManagement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A greyscale Photoshop file must not carry the page's RGB profile: Photoshop rejects the mismatch. */
class GreyPsdProfileTest {
    @Test fun aGreyscalePsdLeavesOutThePagesRgbProfile() {
        val rgbProfile = File.createTempFile("adobe-rgb", ".icc").apply { writeBytes(ByteArray(400) { (it % 251).toByte() }) }
        val page = InkPage(colorManagement = PageColorManagement(assignedProfile = rgbProfile.path))
        fun profile(mode: ExportColorMode) = layeredPsdProfile(page, PageRasterExportOptions(format = RasterFileFormat.PSD, colorMode = mode),
            PsdFormat.of(RasterFileFormat.PSD, mode, false))
        try {
            assertEquals(400, profile(ExportColorMode.COLOR)?.size)
            assertNull(profile(ExportColorMode.GRAYSCALE))
        } finally { rgbProfile.delete() }
    }
}
