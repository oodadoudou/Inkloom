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
    private val page = 4096; private val centre = 2048; private val radius = 300

    /** A 400 px view of a 4096 px page holding one black ring a pixel wide around its centre. */
    private fun ringView(): InkCanvasView {
        val surface = PixelTileSurface(page, page)
        surface.beginWrite("ring").use { write ->
            for (y in centre - radius - 2..centre + radius + 2) for (x in centre - radius - 2..centre + radius + 2)
                if (abs(hypot((x - centre).toDouble(), (y - centre).toDouble()) - radius) < .75) write.setPixel(x, y, Color.BLACK)
            write.commit().close()
        }
        return InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = page.toFloat(); pageModelHeight = page.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
        }
    }

    private fun tapCentre(view: InkCanvasView) {
        fun stylus(action: Int, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = 200f; y = 200f; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 10L)
        stylus(MotionEvent.ACTION_UP, 30L)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun aMagicWandTapOnA4096PageStopsAtAOnePixelLine() {
        val view = ringView().apply {
            bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime().stateFor("doc", "page", page, page))
            tool = EditorTool.SELECT
            selectionShape = app.inkloom.settings.SelectionShape.MAGIC_WAND
        }
        tapCentre(view)
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot()) { "the tap selected nothing" }
        assertEquals(page to page, mask.logicalWidth to mask.logicalHeight)
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }

    @Test fun aBucketTapOnA4096PageStopsAtAOnePixelLine() {
        var committed: MaskTileSurfaceSnapshot? = null
        val view = ringView().apply {
            tool = EditorTool.FILL
            onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        }
        tapCentre(view)
        val mask = requireNotNull(committed) { "the tap filled nothing" }
        assertEquals(page to page, mask.logicalWidth to mask.logicalHeight)
        assertEquals("inside the line", 255, mask.alphaAt(centre + radius - 4, centre))
        assertEquals("beyond the line", 0, mask.alphaAt(centre + radius + 4, centre))
        assertEquals("far outside", 0, mask.alphaAt(100, 100))
    }
}
