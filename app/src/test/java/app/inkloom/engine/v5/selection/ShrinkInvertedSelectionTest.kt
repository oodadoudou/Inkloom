package app.inkloom.engine.v5.selection

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import app.inkloom.engine.v5.tools.NativeRasterOps
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Shrink treats the page edge as the selection's edge, and nothing else: not the edges of the tiles it works in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ShrinkInvertedSelectionTest {
    private val width = 1200
    private val height = 900

    private fun selectedRow(mask: SparseAlphaMask, y: Int) = (0 until width).filter { mask.surface.snapshot().alphaAt(it, y) >= 128 }
    private fun selectedColumn(mask: SparseAlphaMask, x: Int) = (0 until height).filter { mask.surface.snapshot().alphaAt(x, it) >= 128 }

    @Test fun shrinkingAnInvertedSelectionLeavesNoFramesAroundItsTiles() {
        val square = Bitmap.createBitmap(IntArray(60 * 60) { Color.WHITE }, 60, 60, Bitmap.Config.ARGB_8888)
        val inverted = requireNotNull(SparseAlphaMask.fromBitmapRegion(square, 500, 420, width, height)).inverted()
        val shrunk = requireNotNull(inverted.morphed(4, dilate = false, shape = NativeRasterOps.MORPH_ROUND))
        // The page edge and a round 4 px ring around the hole leave the selection; everything else stays.
        assertEquals((4..495) + (564..1195), selectedRow(shrunk, 450))
        assertEquals((4..415) + (484..895), selectedColumn(shrunk, 530))
        assertEquals((4..1195).toList(), selectedRow(shrunk, 300))
    }

    @Test fun selectAllShrinksFromThePageEdges() {
        val all = requireNotNull(SparseAlphaMask.full(width.toFloat(), height.toFloat()))
        val shrunk = requireNotNull(all.morphed(5, dilate = false, shape = NativeRasterOps.MORPH_ROUND))
        assertEquals((5..1194).toList(), selectedRow(shrunk, 450))
        assertEquals((5..894).toList(), selectedColumn(shrunk, 600))
    }

    @Test fun shrinkingPastTheSelectionsSizeDeselects() {
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply { layout(0, 0, 400, 400) }
        view.invertSelection()
        view.shrinkSelection(5000f, fromPageEdge = true)
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse("a selection is still there", view.clearSelection())
    }
}
