package app.inkloom

import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.surface.MaskComposeMode
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** What the Information palette reads from the canvas: the pointer and the selection in canvas pixels. */
@RunWith(AndroidJUnit4::class)
class CanvasInformationWindowTest {
    @Test fun informationGivesThePointerAndTheSelectionInCanvasPixels() {
        val surface = PixelTileSurface(128, 128, 64)
        val mask = MaskTileSurface(128, 128, 64)
        mask.beginWrite("selection").use { write ->
            write.composeAlpha(PixelRect(32, 32, 64, 96), ByteArray(32 * 64) { -1 }, mode = MaskComposeMode.REPLACE)
            write.commit().close()
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 256, 256)
                tool = EditorTool.PEN
                pageModelWidth = 128f; pageModelHeight = 128f; activeLayerId = "paint"
                setRasterLayerSurfaces(mapOf("paint" to surface))
                bindDocumentSelectionState(DocumentSelectionRuntime(64).stateFor("draft", "page", 128, 128))
            }
            assertNull("no pointer yet", view.information().pointerX)
            assertNull("nothing selected", view.information().selectionWidth)
            view.replaceSelectionFromMask(mask.snapshot())
            val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
            val coords = MotionEvent.PointerCoords().apply { x = 128f; y = 64f; pressure = 1f; size = .1f; touchMajor = 8f }
            listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEachIndexed { index, action ->
                val event = MotionEvent.obtain(0L, index * 20L, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
                try { view.onTouchEvent(event) } finally { event.recycle() }
            }
            val information = view.information()
            assertEquals("the middle of a 256 px view over a 128 px canvas", 64, information.pointerX)
            assertEquals(32, information.pointerY)
            assertEquals(32, information.selectionWidth)
            assertEquals(64, information.selectionHeight)
            assertNull("no transform is open", information.angle)
        }
    }
}
