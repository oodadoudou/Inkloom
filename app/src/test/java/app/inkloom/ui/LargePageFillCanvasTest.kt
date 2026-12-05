package app.inkloom.ui

import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot

/** On a large page the bucket fills in page pixels, so a one-pixel line still holds the fill. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargePageFillCanvasTest {
    @Test fun aBucketTapOnA4096PageStopsAtAOnePixelLine() {
        val page = 4096; val centre = 2048; val radius = 300
        val surface = PixelTileSurface(page, page)
        surface.beginWrite("ring").use { write ->
            for (y in centre - radius - 2..centre + radius + 2) for (x in centre - radius - 2..centre + radius + 2)
                if (abs(hypot((x - centre).toDouble(), (y - centre).toDouble()) - radius) < .75) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        var committed: MaskTileSurfaceSnapshot? = null
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = page.toFloat(); pageModelHeight = page.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            tool = EditorTool.FILL
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        fun stylus(action: Int, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = 200f; y = 200f; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 10L)
        stylus(MotionEvent.ACTION_UP, 30L)
        shadowOf(Looper.getMainLooper()).idle()
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        assertEquals(page to page, mask.logicalWidth to mask.logicalHeight)
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }
}
