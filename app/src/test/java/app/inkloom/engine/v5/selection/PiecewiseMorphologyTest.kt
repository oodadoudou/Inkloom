package app.inkloom.engine.v5.selection

import android.graphics.Bitmap
import android.graphics.Color
import app.inkloom.engine.v5.surface.PixelRect
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A selection as large as the page is expanded and shrunk in pieces; the pieces must give exactly the one-pass result. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class PiecewiseMorphologyTest {
    private val width = 700
    private val height = 520

    private fun blobs(): SparseAlphaMask {
        val pixels = IntArray(width * height) { index ->
            val x = index % width; val y = index / width
            val inside = listOf(Triple(150, 140, 110), Triple(420, 300, 170), Triple(640, 60, 50), Triple(80, 470, 60))
                .any { (cx, cy, r) -> (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r } || (y in 250..262 && x in 0 until width)
            if (inside) Color.WHITE else Color.TRANSPARENT
        }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return requireNotNull(SparseAlphaMask.fromBitmapRegion(bitmap, 0, 0, width, height))
    }

    private fun SparseAlphaMask?.alpha(): ByteArray = this?.surface?.snapshot()?.copyAlpha(PixelRect(0, 0, width, height)) ?: ByteArray(width * height)

    @Test fun piecesGiveTheOnePassResult() {
        for (mask in listOf(blobs(), blobs().inverted())) for (shape in listOf(-1, 0, 1)) for (dilate in listOf(true, false)) for (radius in listOf(1, 6, 23)) {
            val whole = mask.morphed(radius, dilate, shape).alpha()
            val pieces = mask.morphed(radius, dilate, shape, workPixels = 120L * 120L).alpha()
            val differing = whole.indices.count { whole[it] != pieces[it] }
            assertTrue("shape=$shape dilate=$dilate radius=$radius default=${mask.surface.snapshot().defaultAlpha}: $differing pixels differ",
                differing == 0)
        }
    }
}
