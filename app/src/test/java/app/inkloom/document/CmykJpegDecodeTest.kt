package app.inkloom.document

import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A CMYK JPEG decodes to the colours of its inks: no ink is white paper, full black is black, full cyan is cyan. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CmykJpegDecodeTest {
    @Test fun inksDecodeToTheirColours() {
        val bytes = ByteArrayOutputStream().also { out ->
            CmykJpegWriter.write(out, 48, 16, 95, 300f, null) { _, row ->
                for (x in 0 until 48) {
                    row.fill(0, x * 4, x * 4 + 4)
                    when (x / 16) { 1 -> row[x * 4 + 3] = -1; 2 -> row[x * 4] = -1 }
                }
            }
        }.toByteArray()
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) { "Not decodable" }
        fun near(x: Int, r: Int, g: Int, b: Int) = bitmap.getPixel(x, 8).let { p ->
            Math.abs((p shr 16 and 255) - r) < 24 && Math.abs((p shr 8 and 255) - g) < 24 && Math.abs((p and 255) - b) < 24 }
        assertTrue("paper", near(8, 255, 255, 255))
        assertTrue("black", near(24, 0, 0, 0))
        assertTrue("cyan", near(40, 0, 255, 255))
    }
}
