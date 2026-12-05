package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Close gap stops a fill leaking through small breaks; it must not keep the fill away from the lines. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class CloseGapFillTest {
    private fun lineArt(width: Int, height: Int, ink: (Int, Int) -> Boolean): Bitmap =
        Bitmap.createBitmap(IntArray(width * height) { if (ink(it % width, it / width)) Color.BLACK else Color.WHITE }, width, height, Bitmap.Config.ARGB_8888)
            .copy(Bitmap.Config.ARGB_8888, true)

    private fun FloodFill.Result.filled(x: Int, y: Int) =
        !isEmpty && x in left..right && y in top..bottom && (mask.getPixel(x - left, y - top) ushr 24) > 127

    @Test fun aClosedGapFillReachesTheLinesAndANarrowAreaStillFills() {
        // A box from 10 to 49 with a 2 px break in its top edge.
        val box = lineArt(60, 60) { x, y ->
            val edge = (x == 10 || x == 49) && y in 10..49 || (y == 10 || y == 49) && x in 10..49
            edge && !(y == 10 && x in 29..30)
        }
        val fill = FloodFill.fill(box, 30, 30, tolerance = 10, closeGapPixels = 4, antiAlias = false)
        assertFalse("leaked through the break", fill.filled(2, 2))
        for ((x, y) in listOf(11 to 30, 48 to 30, 30 to 48, 20 to 11))
            assertTrue("unfilled band at ($x, $y)", fill.filled(x, y))
        // A closed strip 3 px wide, narrower than the gap: a tap inside it still fills it.
        val strip = lineArt(60, 30) { x, y -> y == 10 || y == 14 || (x == 5 || x == 54) && y in 10..14 }
        val narrow = FloodFill.fill(strip, 30, 12, tolerance = 10, closeGapPixels = 4, antiAlias = false)
        assertTrue("a tap in a narrow area filled nothing", narrow.filled(30, 12) && narrow.filled(50, 12))
    }
}
