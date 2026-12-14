package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.document.FloodFill
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.ReferenceTarget
import app.inkloom.settings.SelectionShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The magic wand in colour-difference mode at ±64 on the page's edges: seeds on each edge and
 * corner, seeds outside the page, and an infinite canvas grown by a tile so the drawing sits off
 * the page's old origin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WandEdgeSeedsTest {
    /** A 400 px page grown by one 128 px tile on the left and one below: the box now sits at x + 128. */
    private val pageWidth = 528
    private val pageHeight = 528
    private val grown = 128

    /** A 12 px box, outside 228..439 x 100..311 on the grown page. */
    private fun box(x: Int, y: Int) = x in grown + 100..grown + 311 && y in 100..311 &&
        !(x in grown + 112..grown + 299 && y in 112..299)

    private fun page(): PixelTileSurface = PixelTileSurface(pageWidth, pageHeight).also { surface ->
        surface.beginWrite("art").use { write ->
            for (y in 0 until pageHeight) for (x in 0 until pageWidth) if (box(x, y)) write.setPixel(x, y, Color.rgb(40, 40, 40))
            write.commit().close()
        }
    }

    private fun wand(surface: PixelTileSurface) = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
        layout(0, 0, pageWidth, pageHeight)
        pageModelWidth = pageWidth.toFloat(); pageModelHeight = pageHeight.toFloat()
        activeLayerId = "ink"
        setRasterLayerSurfaces(mapOf("ink" to surface))
        bindDocumentSelectionState(DocumentSelectionRuntime().stateFor("doc", "page", pageWidth, pageHeight))
        tool = EditorTool.SELECT
        selectionShape = SelectionShape.MAGIC_WAND
        selectionEnclosedTransparent = false
        selectionContiguous = true
        referenceTarget = ReferenceTarget.ALL_VISIBLE
        selectionThreshold = 64.5f / 255f
    }

    private fun tap(view: InkCanvasView, x: Int, y: Int) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { this.x = x.toFloat(); this.y = y.toFloat(); pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, if (action == MotionEvent.ACTION_DOWN) 10L else 26L, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_STYLUS, 0).also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        shadowOf(Looper.getMainLooper()).idle()
        view.flushPendingMaskPublications()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun InkCanvasView.alpha(x: Int, y: Int) = selectionMaskSurfaceSnapshot()?.alphaAt(x, y) ?: 0

    @Test fun seedsOnEveryEdgeAndCornerOfAGrownPageTakeTheOutsideArea() {
        val surface = page()
        val seeds = listOf(0 to 0, pageWidth - 1 to 0, 0 to pageHeight - 1, pageWidth - 1 to pageHeight - 1,
            pageWidth / 2 to 0, pageWidth / 2 to pageHeight - 1, 0 to pageHeight / 2, pageWidth - 1 to pageHeight / 2,
            grown - 1 to 200, grown to 200)
        for ((x, y) in seeds) {
            val view = wand(surface)
            tap(view, x, y)
            assertEquals("seed $x,$y is selected", 255, view.alpha(x, y))
            assertEquals("seed $x,$y reaches the far corner", 255, view.alpha(if (x < pageWidth / 2) pageWidth - 1 else 0, if (y < pageHeight / 2) pageHeight - 1 else 0))
            assertEquals("seed $x,$y stops at the line", 0, view.alpha(grown + 105, 200))
            assertEquals("seed $x,$y leaves the inside", 0, view.alpha(grown + 200, 200))
        }
    }

    @Test fun aSeedInsideTheOffsetBoxTakesOnlyTheInside() {
        val view = wand(page())
        tap(view, grown + 200, 200)
        assertEquals(255, view.alpha(grown + 200, 200))
        assertEquals(255, view.alpha(grown + 113, 113))
        assertEquals(0, view.alpha(grown + 105, 200))
        assertEquals("the grown tile stays out", 0, view.alpha(10, 200))
    }

    @Test fun theFloodTakesEdgeSeedsAndRefusesSeedsOutsideTheBitmap() {
        val bitmap = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            for (y in 0 until 48) setPixel(31, y, Color.BLACK)
        }
        for ((x, y) in listOf(0 to 0, 63 to 0, 0 to 47, 63 to 47, 10 to 0, 10 to 47, 0 to 20, 63 to 20)) {
            val result = FloodFill.fill(bitmap, x, y, 64)
            assertTrue("seed $x,$y fills", result.right >= result.left)
            assertEquals("seed $x,$y keeps to its side", if (x < 31) 0 else 32, result.left)
            assertEquals("seed $x,$y keeps to its side", if (x < 31) 30 else 63, result.right)
            assertEquals("seed $x,$y runs the full height", 47, result.bottom - result.top)
        }
        for ((x, y) in listOf(-1 to 0, 64 to 0, 0 to -1, 0 to 48, 1_000_000 to 5, -1_000_000 to -1_000_000)) {
            val result = FloodFill.fill(bitmap, x, y, 64)
            assertTrue("seed $x,$y fills nothing", result.right < result.left)
        }
    }
}
