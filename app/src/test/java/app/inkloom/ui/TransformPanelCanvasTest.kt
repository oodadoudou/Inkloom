package app.inkloom.ui

import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.RasterSelectionTransformSession
import app.inkloom.engine.v5.tools.SelectionInterpolation
import app.inkloom.engine.v5.tools.SelectionTransformMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The transform panel driving the canvas: cancel, OK and its undo step, whole layers, grown infinite pages, resampling phases. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TransformPanelCanvasTest {
    private fun colour(x: Int, y: Int) = (0xff shl 24) or ((x * 37 + y * 11) and 255 shl 16) or ((x * 5 + y * 29) and 255 shl 8) or ((x * 17 + 3) and 255)

    private fun surface(width: Int, height: Int, vararg areas: PixelRect) = PixelTileSurface(width, height).apply {
        beginWrite("paint").use { write ->
            areas.forEach { area -> for (y in area.top until area.bottom) for (x in area.left until area.right) write.setPixel(x, y, colour(x, y)) }
            write.commit().close()
        }
    }

    /** A view of [layer] at [viewWidth] × [viewHeight] showing the whole page, with a document selection to hold. */
    private fun view(layer: PixelTileSurface, viewWidth: Int = 400, viewHeight: Int = 400) =
        InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, viewWidth, viewHeight)
            pageModelWidth = layer.logicalWidth.toFloat(); pageModelHeight = layer.logicalHeight.toFloat()
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to layer))
            bindDocumentSelectionState(DocumentSelectionRuntime().stateFor("doc", "page", layer.logicalWidth, layer.logicalHeight))
        }

    private fun select(view: InkCanvasView, width: Int, height: Int, area: PixelRect) {
        val mask = MaskTileSurface(width, height).apply {
            beginWrite("rectangle").use { write ->
                for (y in area.top until area.bottom) for (x in area.left until area.right) write.setAlpha(x, y, 255)
                write.commit().close()
            }
        }.snapshot()
        assertTrue(view.replaceSelectionFromMask(mask))
    }

    private fun pixels(surface: PixelTileSurface) = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight))

    private fun maskBytes(mask: MaskTileSurfaceSnapshot?) = mask?.copyAlpha(PixelRect(0, 0, mask.logicalWidth, mask.logicalHeight))

    /** A pen drag on the view, in view pixels; [lift] false leaves the pen down. */
    private fun drag(view: InkCanvasView, from: Pair<Float, Float>, to: Pair<Float, Float>, lift: Boolean = true) {
        fun stylus(action: Int, time: Long, point: Pair<Float, Float>) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = point.first; y = point.second; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 10L, from)
        for (step in 1..4) stylus(MotionEvent.ACTION_MOVE, 10L + step * 16L,
            from.first + (to.first - from.first) * step / 4f to from.second + (to.second - from.second) * step / 4f)
        if (lift) stylus(MotionEvent.ACTION_UP, 90L, to)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun cancelPutsTheLayerAndTheSelectionBackByteForByte() {
        val layer = surface(200, 200, PixelRect(20, 20, 180, 180))
        val view = view(layer).apply { selectionInterpolation = SelectionInterpolation.LANCZOS3 }
        select(view, 200, 200, PixelRect(40, 40, 120, 100))
        val before = pixels(layer)
        val selection = maskBytes(view.selectionMaskSurfaceSnapshot())
        assertTrue(view.enterFreeTransform())
        drag(view, 160f to 140f, 200f to 170f)
        view.setSelectionTransformMode(SelectionTransformMode.DISTORT)
        drag(view, 80f to 80f, 60f to 50f)
        view.rotateSelectionTransform90(clockwise = false)
        view.flipSelection(horizontal = true)
        assertFalse(before.contentEquals(pixels(layer)))
        assertTrue(view.finishSelectionTransform(apply = false))
        assertArrayEquals(before, pixels(layer))
        assertArrayEquals(selection, maskBytes(view.selectionMaskSurfaceSnapshot()))
        assertNull(view.selectionTransformUiState)
    }

    @Test fun cancellingAWholeLayerTransformPutsItBackByteForByte() {
        val layer = surface(200, 200, PixelRect(30, 50, 90, 70))
        val view = view(layer)
        val before = pixels(layer)
        assertTrue(view.enterFreeTransform())
        drag(view, 120f to 120f, 250f to 300f)
        view.rotateSelectionTransform90(clockwise = true)
        assertTrue(view.finishSelectionTransform(apply = false))
        assertArrayEquals(before, pixels(layer))
    }

    @Test fun okIsOneUndoStepAndRedoGivesTheSameResult() {
        val layer = surface(200, 200, PixelRect(20, 20, 180, 180))
        val view = view(layer)
        select(view, 200, 200, PixelRect(40, 40, 121, 100))
        val before = pixels(layer)
        val selection = maskBytes(view.selectionMaskSurfaceSnapshot())
        assertTrue(view.enterFreeTransform())
        view.rotateSelectionTransform90(clockwise = true)
        view.nudgeSelection(12f, -5f)
        assertTrue(view.finishSelectionTransform(apply = true))
        val after = pixels(layer)
        val movedSelection = maskBytes(view.selectionMaskSurfaceSnapshot())
        assertFalse(before.contentEquals(after))
        view.undo()
        assertArrayEquals("one undo takes the whole transform back", before, pixels(layer))
        assertArrayEquals(selection, maskBytes(view.selectionMaskSurfaceSnapshot()))
        view.redo()
        assertArrayEquals(after, pixels(layer))
        assertArrayEquals(movedSelection, maskBytes(view.selectionMaskSurfaceSnapshot()))
    }

    @Test fun aSelectionOnAGrownInfinitePageMovesOnlyItsPixelsAndUndoesExactly() {
        // An infinite page grown twice past its 1600 px start, with work far out near its corner.
        val width = 1600 + 3 * 128; val height = 1600 + 2 * 128
        val inside = PixelRect(1700, 1500, 1761, 1540)
        val outside = PixelRect(1800, 1500, 1850, 1540)
        val layer = surface(width, height, inside, outside)
        val view = view(layer, 400, 400 * height / width)
        select(view, width, height, PixelRect(1690, 1490, 1771, 1550))
        val before = pixels(layer)
        assertTrue(view.enterFreeTransform())
        view.rotateSelectionTransform90(clockwise = true)
        view.nudgeSelection(-640f, -900f)
        assertTrue(view.finishSelectionTransform(apply = true))
        val after = pixels(layer)
        fun at(p: IntArray, x: Int, y: Int) = p[y * width + x]
        for (y in outside.top until outside.bottom) for (x in outside.left until outside.right)
            assertEquals("unselected pixel ($x, $y)", at(before, x, y), at(after, x, y))
        for (y in inside.top until inside.bottom) for (x in inside.left until inside.right)
            assertEquals("selected pixel ($x, $y) left its place", 0, at(after, x, y))
        // The selection's box (1690..1771 × 1490..1550, 81 × 60) turns about its centre and moves; whole pixels land on whole pixels.
        val box = PixelRect(1690, 1490, 1771, 1550)
        val left = box.left + (box.width - box.height) / 2 - 640
        val top = box.top + (box.height - box.width) / 2 - 900
        for (y in inside.top until inside.bottom) for (x in inside.left until inside.right) {
            val tx = left + (box.height - 1 - (y - box.top)); val ty = top + (x - box.left)
            assertEquals("moved pixel from ($x, $y)", at(before, x, y), at(after, tx, ty))
        }
        view.undo()
        assertArrayEquals(before, pixels(layer))
        view.redo()
        assertArrayEquals(after, pixels(layer))
    }

    @Test fun undoThroughAnInfinitePagesGrowthGoesToTheSurfaceTheTransformWasDrawnOn() {
        val layer = surface(200, 200, PixelRect(20, 20, 180, 180))
        val view = view(layer)
        select(view, 200, 200, PixelRect(40, 40, 121, 100))
        val before = pixels(layer)
        assertTrue(view.enterFreeTransform())
        view.rotateSelectionTransform90(clockwise = true)
        assertTrue(view.finishSelectionTransform(apply = true))
        val after = pixels(layer)
        // The page grows for the work: its layer is a new, larger surface. Undoing the growth puts the
        // old one back only with the next composition, after one undo has also taken the transform back.
        val grown = surface(328, 328)
        view.setRasterLayerSurfaces(mapOf("ink" to grown))
        view.recordExternalEdit(undo = {}, redo = {}, step = app.inkloom.engine.v5.history.HistoryStep.GROWTH)
        view.undo()
        view.setRasterLayerSurfaces(mapOf("ink" to layer))
        assertArrayEquals(before, pixels(layer))
        view.redo()
        assertArrayEquals(after, pixels(layer))
    }

    @Test fun ctrlTWithNothingSelectedTransformsTheWholeLayerAroundWhatIsDrawn() {
        val drawn = PixelRect(30, 50, 91, 71)
        val layer = surface(200, 200, drawn)
        val view = view(layer)
        val before = pixels(layer)
        assertTrue(view.enterFreeTransform())
        val state = requireNotNull(view.selectionTransformUiState)
        assertEquals(60.5f to 60.5f, state.original.centerX to state.original.centerY)
        assertEquals(61f to 21f, state.original.width to state.original.height)
        view.rotateSelectionTransform90(clockwise = false)
        assertTrue(view.finishSelectionTransform(apply = true))
        val after = pixels(layer)
        // 61 × 21 turns into 21 × 61 about the centre: left 30 + 20, top 50 - 20.
        for (y in drawn.top until drawn.bottom) for (x in drawn.left until drawn.right) {
            val tx = 50 + (y - drawn.top); val ty = 30 + (drawn.width - 1 - (x - drawn.left))
            assertEquals("($x, $y)", before[y * 200 + x], after[ty * 200 + tx])
        }
        assertTrue("no selection is left behind", view.selectionMaskSurfaceSnapshot()?.isEmpty != false)
        view.undo()
        assertArrayEquals(before, pixels(layer))
    }

    @Test fun draggingDrawsWithTheQuickMethodRestingWithThePreviewAndOkWithTheResultsMethod() {
        val area = PixelRect(40, 40, 100, 100)
        val layer = surface(200, 200, area)
        val view = view(layer).apply {
            transformDragInterpolation = SelectionInterpolation.NEAREST
            transformPreviewInterpolation = SelectionInterpolation.BILINEAR
            selectionInterpolation = SelectionInterpolation.BICUBIC
        }
        val palette = pixels(layer).toSet()
        select(view, 200, 200, area)
        assertTrue(view.enterFreeTransform())
        // The bottom-right corner handle, dragged out to scale 1.37 × 1.21 with the pen still down.
        drag(view, 200f to 200f, 244.4f to 225.2f, lift = false)
        assertTrue("nearest only copies pixels", pixels(layer).all { it in palette })
        drag(view, 244.4f to 225.2f, 244.4f to 225.2f)
        val preview = pixels(layer)
        assertFalse("bilinear blends neighbours once let go", preview.all { it in palette })
        val state = requireNotNull(view.selectionTransformUiState)
        assertNotEquals(state.original, state.pose)
        val expected = surface(200, 200, area).also { copy ->
            val mask = MaskTileSurface(200, 200).apply {
                beginWrite("area").use { write -> for (y in area.top until area.bottom) for (x in area.left until area.right) write.setAlpha(x, y, 255); write.commit().close() }
            }.snapshot()
            RasterSelectionTransformSession(copy, mask).use {
                it.update(state.pose.rasterMappingFrom(state.original), SelectionInterpolation.BICUBIC)
                it.commit()?.transactionRecord?.close()
            }
        }
        assertTrue(view.finishSelectionTransform(apply = true))
        assertArrayEquals("OK draws the result with bicubic", pixels(expected), pixels(layer))
        assertFalse(preview.contentEquals(pixels(layer)))
    }
}
