package app.inkloom.engine.v5.tools

import app.inkloom.document.LiquifyMode
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiquifyDetailTest {
    /** One-pixel lines 8 px apart, drawn together to a third: each stays one unbroken, evenly strong line. */
    @Test fun thinLinesStayWholeWhenPinchedTogether() {
        val surface = PixelTileSurface(400, 400)
        surface.beginWrite("lines").use { write ->
            for (y in 0 until 400) for (x in 0 until 400 step 8) write.setPixel(x, y, 0xff000000.toInt())
            write.commit().close()
        }
        val state = RasterLiquifyReconstructionState(surface)
        RasterTileLiquifySession(surface, null, state).use { contact ->
            repeat(10) { contact.deform(200f, 200f, 200f, 200f, 150f, 1f, 1f, LiquifyMode.PINCH) }
            val live = unevenness(contact.previewSnapshot())
            contact.commit().close()
            val settled = unevenness(surface.snapshot())
            println("unevenness live $live settled $settled")
            assertTrue("live $live, settled $settled", settled < .12 && settled < live / 2)
        }
    }

    /** How much the ink of one line differs from the next one's, as a share of the ink of a line. */
    private fun unevenness(snapshot: PixelTileSurfaceSnapshot): Double {
        val picture = PixelTileBitmapAdapter.render(snapshot)
        try {
            val ink = (170 until 230).map { x -> android.graphics.Color.alpha(picture.getPixel(x, 200)) }
            val lines = mutableListOf<Int>()
            var sum = 0
            for (at in 1 until ink.size - 1) {
                sum += ink[at]
                if (ink[at] <= ink[at - 1] && ink[at] < ink[at + 1]) { lines += sum; sum = 0 }
            }
            val whole = lines.drop(1)
            return whole.maxOf { kotlin.math.abs(it - whole.average()) } / whole.average()
        } finally { picture.recycle() }
    }
}
