package app.inkloom

import android.graphics.Bitmap
import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.RasterBlendMode
import app.inkloom.engine.v5.tools.RasterTileBlendSession
import app.inkloom.model.BlendToolMode
import app.inkloom.model.EditorTool
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Blend › Blur softens pixels where the brush passes and carries nothing along the stroke. */
@RunWith(AndroidJUnit4::class)
class BlendBlurTest {
    @Test fun blurSessionSoftensAHardEdgeInPlaceAndUndoRestoresIt() {
        val surface = halfBlack()
        val session = RasterTileBlendSession(surface, mode = RasterBlendMode.BLUR)
        // Along the edge, so a smear would carry nothing across it either.
        session.blend(100f, 20f, 100f, 180f, 30f, 1f, .5f)
        val preview = session.previewSnapshot()
        val inside = Color.alpha(preview.pixelAt(98, 100))
        val outside = Color.alpha(preview.pixelAt(103, 100))
        assertTrue("the opaque side thins: $inside", inside in 1..250)
        assertTrue("the clear side gains a soft edge: $outside", outside in 5..254)
        assertEquals("far pixels are untouched", 255, Color.alpha(preview.pixelAt(20, 100)))
        assertEquals(0, Color.alpha(preview.pixelAt(190, 100)))
        val record = session.commit()
        surface.apply(record, PixelTileSurface.HistoryDirection.UNDO)
        assertEquals(255, Color.alpha(surface.pixelAt(98, 100)))
        assertEquals(0, Color.alpha(surface.pixelAt(103, 100)))
        record.close()
        session.close()
    }

    @Test fun theBlurPresetSoftensTheCanvasWhereTheBrushPasses() {
        val surface = halfBlack()
        val blur = requireNotNull(SystemBrushCatalog.byId("system-blend-blur"))
        assertEquals(BlendToolMode.BLUR, blur.toolBinding.blendMode)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var view: InkCanvasView
        instrumentation.runOnMainSync {
            view = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200); activeLayerId = "paint"
                setRasterLayerSurfaces(mapOf("paint" to surface))
                applyBrushConfiguration(EditorTool.SMUDGE, AppSettings(), blur, 400f, 1f, Color.BLACK, EraserPreset.NORMAL_FREE)
            }
            assertEquals(BlendToolMode.BLUR, view.smudgeBlendMode)
            listOf(Triple(MotionEvent.ACTION_DOWN, 100f, 30f), Triple(MotionEvent.ACTION_MOVE, 100f, 100f),
                Triple(MotionEvent.ACTION_MOVE, 100f, 170f), Triple(MotionEvent.ACTION_UP, 100f, 170f)).forEachIndexed { index, (action, x, y) ->
                stylus(index * 16L, action, x, y).also { try { view.onTouchEvent(it) } finally { it.recycle() } }
            }
            view.flushRealtimeToolFrame()
        }
        val inside = Color.alpha(surface.pixelAt(98, 100))
        val outside = Color.alpha(surface.pixelAt(103, 100))
        assertTrue("edge softened: $inside / $outside", inside < 255 && outside > 0)
        assertEquals("nothing smeared far along", 0, Color.alpha(surface.pixelAt(190, 100)))
    }

    private fun halfBlack(): PixelTileSurface {
        val seed = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        for (y in 0 until 200) for (x in 0 until 100) seed.setPixel(x, y, Color.BLACK)
        return PixelTileBitmapAdapter.import(seed).also { seed.recycle() }
    }

    private fun stylus(time: Long, action: Int, x: Float, y: Float): MotionEvent {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f }
        return MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
    }
}
