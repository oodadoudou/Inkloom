package app.inkloom.ui

import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.document.FillSubTool
import app.inkloom.settings.SelectionShape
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

/** On a large page the lasso fill, the leftover pen and Shrink selection work in page pixels, not the view's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargePageLassoToolsTest {
    private val page = 4096
    private val view = 400f

    private fun canvas(draw: (Int, Int) -> Int?): Pair<InkCanvasView, PixelTileSurface> {
        val surface = PixelTileSurface(page, page)
        surface.beginWrite("art").use { write ->
            for (y in 0 until page) for (x in 0 until page) draw(x, y)?.let { write.setPixel(x, y, it) }
            write.commit().close()
        }
        return InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, view.toInt(), view.toInt())
            pageModelWidth = page.toFloat(); pageModelHeight = page.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
        } to surface
    }

    /** A stylus stroke through page pixel points. */
    private fun stroke(target: InkCanvasView, vararg pagePoints: Int) {
        val last = pagePoints.size / 2 - 1
        for (i in 0..last) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply {
                x = pagePoints[2 * i] * view / page; y = pagePoints[2 * i + 1] * view / page; pressure = 1f; size = .01f
            }
            val action = when (i) { 0 -> MotionEvent.ACTION_DOWN; last -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            MotionEvent.obtain(10L, 10L + i * 16L, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { target.onTouchEvent(it) } finally { it.recycle() } }
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun square(left: Int, top: Int, right: Int, bottom: Int): IntArray {
        val points = mutableListOf<Int>()
        fun edge(x0: Int, y0: Int, x1: Int, y1: Int) { for (s in 0 until 10) { points += x0 + (x1 - x0) * s / 10; points += y0 + (y1 - y0) * s / 10 } }
        edge(left, top, right, top); edge(right, top, right, bottom); edge(right, bottom, left, bottom); edge(left, bottom, left, top)
        points += left; points += top
        return points.toIntArray()
    }

    @Test fun aLassoFillEndsAtTheLassoInPagePixels() {
        val (canvas, _) = canvas { _, _ -> null }
        var committed: MaskTileSurfaceSnapshot? = null
        canvas.tool = EditorTool.FILL
        canvas.fillSubTool = FillSubTool.LASSO_FILL
        canvas.onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        stroke(canvas, *square(1000, 1000, 3000, 3000))
        val mask = requireNotNull(committed) { "the lasso filled nothing" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / page, y * mask.logicalHeight / page)
        assertEquals("inside", 255, alpha(2000, 2000))
        assertEquals("just inside the lasso", 255, alpha(1003, 2000))
        assertEquals("just outside the lasso", 0, alpha(996, 2000))
    }

    @Test fun theLeftoverPenStopsAtPaintedPixelsInPagePixels() {
        // A painted band from x 2000 to 2400; the pen crosses it.
        val (canvas, _) = canvas { x, y -> if (x in 2000..2400 && y in 1500..2500) Color.rgb(40, 40, 200) else null }
        var committed: MaskTileSurfaceSnapshot? = null
        canvas.tool = EditorTool.FILL
        canvas.fillSubTool = FillSubTool.LEFTOVER_PEN
        canvas.pagePaperColor = Color.WHITE
        canvas.onSparseFillCommitted = { mask, _, _, _ -> committed = mask }
        stroke(canvas, *IntArray(42) { if (it % 2 == 0) 1600 + it / 2 * 50 else 2000 })
        val mask = requireNotNull(committed) { "the leftover pen filled nothing" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / page, y * mask.logicalHeight / page)
        assertEquals("unpainted, under the pen", 255, alpha(1980, 2000))
        assertEquals("well inside the painted band", 0, alpha(2020, 2000))
        assertEquals("unpainted past the band", 255, alpha(2420, 2000))
    }

    @Test fun shrinkSelectionClosesOntoAOnePixelRingInPagePixels() {
        val radius = 300
        val (canvas, _) = canvas { x, y -> if (abs(hypot(x - 2048.0, y - 2048.0) - radius) < .75) Color.BLACK else null }
        canvas.bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime().stateFor("doc", "page", page, page))
        canvas.tool = EditorTool.SELECT
        canvas.selectionShape = SelectionShape.SHRINK
        stroke(canvas, *square(1600, 1600, 2500, 2500))
        val mask = requireNotNull(canvas.selectionMaskSurfaceSnapshot()) { "nothing was selected" }
        fun alpha(x: Int, y: Int) = mask.alphaAt(x * mask.logicalWidth / page, y * mask.logicalHeight / page)
        assertEquals("on the ring", 255, alpha(2048 + radius, 2048))
        assertEquals("just outside the ring", 0, alpha(2048 + radius + 3, 2048))
    }

    @Test fun aLassoWithEdgeDrawsItsEdgeOnTheLassoInPagePixels() {
        val (canvas, surface) = canvas { _, _ -> null }
        canvas.tool = EditorTool.FILL
        canvas.fillSubTool = FillSubTool.LASSO_EDGE
        stroke(canvas, *square(1000, 1000, 3000, 3000))
        val pixels = surface.snapshot()
        assert(pixels.pixelAt(2000, 2000) ushr 24 != 0) { "the lasso was not filled" }
        assertEquals("on the lasso, under its edge", 255, pixels.pixelAt(999, 2000) ushr 24)
        assertEquals("well outside the edge", 0, pixels.pixelAt(980, 2000) ushr 24)
    }
}
