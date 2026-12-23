package app.inkloom.ui

import android.os.Looper
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerMask
import app.inkloom.document.LayerMaskCommand
import app.inkloom.document.LayerMaskCommandPlanner
import app.inkloom.document.SelectionMaskCompositor
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.math.sqrt

/** On comic and print pages the selection works in page pixels; pages under the old 1.2 MP cap are unchanged. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class LargePageSelectionTest {
    /** The selection size before page precision (1600 × 2048, 1.2 MP caps). */
    private fun oldSize(w: Float, h: Float): Pair<Int, Int> {
        val d = minOf(1f, 1600f / w, 2048f / h); val dw = w * d; val dh = h * d
        val p = minOf(1f, sqrt(1_200_000f / (dw * dh)))
        return (dw * p).toInt().coerceIn(1, 1600) to (dh * p).toInt().coerceIn(1, 2048)
    }

    @Test fun pagesUnderTheOldCapKeepTheirSelectionSize() {
        for ((w, h) in listOf(64f to 64f, 800f to 600f, 1000f to 1200f, 1095f to 1095f, 1200f to 1000f, 640f to 1800f)) {
            val size = requireNotNull(SelectionMaskCompositor.maskSize(w, h))
            assertEquals("$w × $h", oldSize(w, h), size.width to size.height)
        }
    }

    @Test fun aLargePagesSelectionIsInPagePixels() {
        for ((w, h) in listOf(4096f to 4096f, 4961f to 7016f, 8192f to 8192f)) {
            val size = requireNotNull(SelectionMaskCompositor.maskSize(w, h))
            assertEquals("$w × $h", w.toInt() to h.toInt(), size.width to size.height)
        }
    }

    @Test fun shrinkingBy3PxOnA8192PagePullsTheEdgeIn3PagePixels() {
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400); pageModelWidth = 8192f; pageModelHeight = 8192f
        }
        view.invertSelection()
        view.shrinkSelection(3f, fromPageEdge = true)
        shadowOf(Looper.getMainLooper()).idle()
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot())
        // Full-resolution reference along the top-left corner: page pixels 0..2 leave, 3 and on stay.
        fun selected(pageX: Int, pageY: Int) = mask.alphaAt((pageX.toLong() * mask.logicalWidth / 8192).toInt(), (pageY.toLong() * mask.logicalHeight / 8192).toInt()) >= 128
        val reference = (0 until 24).map { it >= 3 }
        assertEquals(reference, (0 until 24).map { selected(it, 4000) })
        assertEquals(reference, (0 until 24).map { selected(4000, it) })
    }

    /** A mask of [width] × [height] with the right half of the page selected. */
    private fun rightHalf(width: Int, height: Int): MaskTileSurfaceSnapshot {
        val surface = MaskTileSurface(width, height)
        surface.beginWrite("right half").use { write ->
            write.replaceAlpha(PixelRect(width / 2, 0, width, height), ByteArray((width - width / 2) * height) { -1 })
            write.commit().close()
        }
        return surface.snapshot()
    }

    @Test fun aLayerMaskMadeAtTheOldSizeStillHidesTheSelection() {
        val assets = DocumentAssetService(RuntimeEnvironment.getApplication())
        val old = oldSize(8192f, 8192f)
        val visible = MaskTileSurface(old.first, old.second, initialDefaultAlpha = 255).snapshot()
        val layer = InkLayer(name = "Ink", mask = LayerMask(surface = assets.saveMaskTileSurface(visible)))
        val page = InkPage(width = 8192f, height = 8192f, layers = listOf(layer))
        val edit = LayerMaskCommandPlanner(assets).prepare(page, layer.id, LayerMaskCommand.HIDE_SELECTION, rightHalf(8192, 8192))
        val mask = edit.use { assets.loadMaskTileSurface(requireNotNull(it.edit.after?.surface)).snapshot() }
        assertEquals(255, mask.alphaAt(mask.logicalWidth / 4, mask.logicalHeight / 2))
        assertEquals(0, mask.alphaAt(mask.logicalWidth * 3 / 4, mask.logicalHeight / 2))
    }

    @Test fun loadingALayerMaskMadeAtTheOldSizeSelectsItsArea() {
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400); pageModelWidth = 8192f; pageModelHeight = 8192f
        }
        val size = requireNotNull(SelectionMaskCompositor.maskSize(8192f, 8192f))
        view.bindDocumentSelectionState(app.inkloom.engine.v5.selection.DocumentSelectionRuntime().stateFor("doc", "page", size.width, size.height))
        val old = oldSize(8192f, 8192f)
        view.replaceSelectionFromMask(rightHalf(old.first, old.second))
        shadowOf(Looper.getMainLooper()).idle()
        val mask = requireNotNull(view.selectionMaskSurfaceSnapshot())
        assertEquals(0, mask.alphaAt(mask.logicalWidth / 4, mask.logicalHeight / 2))
        assertEquals(255, mask.alphaAt(mask.logicalWidth * 3 / 4, mask.logicalHeight / 2))
    }
}
