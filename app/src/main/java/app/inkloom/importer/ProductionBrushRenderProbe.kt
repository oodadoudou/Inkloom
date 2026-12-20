package app.inkloom.importer

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.tools.RasterLayerPatch
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.CanvasRasterResolution
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushConfiguration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Executes an imported preset through the same InkCanvasView → V5 PaintOp path used by drawing. */
internal class ProductionBrushRenderProbe(context: Context) {
    private val applicationContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    fun probe(brush: ImportedBrush): BrushRenderProbeResult {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return BrushRenderProbeResult.Failed("RENDER_PROBE_MUST_RUN_OFF_MAIN_THREAD")
        }
        val preset = runCatching { BrushPresetV5Import.requirePreset(brush) }.getOrElse {
            return BrushRenderProbeResult.Failed(it.message ?: "INVALID_V5_PRESET")
        }
        val surface = PixelTileSurface(PAGE_WIDTH, PAGE_HEIGHT)
        // An eraser takes paint away and a blending brush only moves it: on an empty page neither leaves a mark.
        if (preset.output == BrushOutput.ERASE) prefill(surface) { Color.BLACK }
        else if (preset.wetMix != null) prefill(surface) { x -> if (x / PROBE_STRIPE % 2 == 0) Color.RED else Color.TRANSPARENT }
        val baselineRevision = surface.revision
        val viewRef = AtomicReference<InkCanvasView?>()
        val patchRef = AtomicReference<RasterLayerPatch?>()
        val rejectionRef = AtomicReference<String?>()
        val setupFailure = AtomicReference<Throwable?>()
        val setup = CountDownLatch(1)
        mainHandler.post {
            runCatching {
                InkCanvasView(applicationContext).also { view ->
                    viewRef.set(view)
                    view.layout(0, 0, PAGE_WIDTH, PAGE_HEIGHT)
                    view.activeLayerId = PROBE_LAYER
                    view.setRasterLayerSurfaces(mapOf(PROBE_LAYER to surface))
                    view.onRasterLayerCommitted = { commit -> patchRef.getAndSet(commit.capturePatch())?.close() }
                    view.onPaintCapabilityRejected = rejectionRef::set
                    view.applyBrushConfiguration(
                        EditorTool.PEN,
                        AppSettings(),
                        brush,
                        brush.defaultSize.coerceIn(MINIMUM_SIZE, MAXIMUM_SIZE),
                        1f,
                        Color.BLACK,
                        EraserPreset.NORMAL_FREE,
                    )
                    view.prepareBrushAssetsNow()
                    drawStroke(view)
                }
            }.onFailure(setupFailure::set)
            setup.countDown()
        }
        if (!setup.await(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            return BrushRenderProbeResult.Failed("PRODUCTION_RENDER_PROBE_SETUP_TIMEOUT")
        }
        setupFailure.get()?.let { return BrushRenderProbeResult.Failed(it.message ?: "PRODUCTION_RENDER_PROBE_SETUP_FAILED") }
        val view = viewRef.get() ?: return BrushRenderProbeResult.Failed("PRODUCTION_RENDER_PROBE_VIEW_MISSING")
        return try {
            view.awaitV5StrokeWorkerIdleForTest()
            val mainDrain = CountDownLatch(1)
            mainHandler.post {
                // The stroke lands by a message of its own, which another thread sent: it may still be waiting behind this one.
                runCatching { view.flushPendingPublications() }.onFailure(setupFailure::set)
                mainDrain.countDown()
            }
            if (!mainDrain.await(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                return BrushRenderProbeResult.Failed("PRODUCTION_RENDER_PROBE_COMMIT_TIMEOUT")
            }
            setupFailure.get()?.let { throw it }
            rejectionRef.get()?.let { return BrushRenderProbeResult.Failed(it) }
            val committed = patchRef.get() != null && surface.revision > baselineRevision
            if (!committed) BrushRenderProbeResult.Failed("EMPTY_PRODUCTION_RASTER_COMMIT")
            else BrushRenderProbeResult.Succeeded
        } catch (failure: Throwable) {
            BrushRenderProbeResult.Failed(failure.message ?: "PRODUCTION_RENDER_PROBE_FAILED")
        } finally {
            patchRef.getAndSet(null)?.close()
            mainHandler.post {
                view.onRasterLayerCommitted = null
                view.onPaintCapabilityRejected = {}
                view.setRasterLayerSurfaces(emptyMap())
            }
        }
    }

    /** Paints the probe page in columns of [colorAt] its x. */
    private fun prefill(surface: PixelTileSurface, colorAt: (Int) -> Int) {
        val transaction = surface.beginWrite("Import render probe backdrop")
        val size = surface.tileSize
        for (row in 0..(PAGE_HEIGHT - 1) / size) for (column in 0..(PAGE_WIDTH - 1) / size) {
            transaction.editTile(PixelTileKey(column, row)) { pixels, rowStride ->
                for (index in pixels.indices) pixels[index] = colorAt(column * size + index % rowStride)
            }
        }
        transaction.commit().close()
    }

    /**
     * A stroke as a hand draws it, pressing to full force with the pen leaning. A brush may leave
     * nothing under a light touch or an upright pen, and that is how it was made, not a fault.
     */
    private fun drawStroke(view: InkCanvasView) {
        val start = SystemClock.uptimeMillis()
        for (step in 0..STROKE_STEPS) {
            val way = step / STROKE_STEPS.toFloat()
            val action = when (step) { 0 -> MotionEvent.ACTION_DOWN; STROKE_STEPS -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE }
            dispatch(view, action, 450f + 700f * way, PAGE_HEIGHT / 2f - 60f * kotlin.math.sin(Math.PI.toFloat() * way),
                (.4f + way).coerceAtMost(1f), start, start + step * STEP_MILLIS)
        }
    }

    private fun dispatch(view: InkCanvasView, action: Int, x: Float, y: Float, force: Float, downTime: Long, eventTime: Long) {
        val properties = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        })
        val coordinates = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = force
            size = .1f
            setAxisValue(MotionEvent.AXIS_TILT, PEN_TILT)
        })
        MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            properties,
            coordinates,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_STYLUS,
            0,
        ).also { event ->
            try {
                check(view.onTouchEvent(event)) { "PRODUCTION_INPUT_NOT_CONSUMED" }
            } finally {
                event.recycle()
            }
        }
    }

    private companion object {
        /** The page brush sizes are measured on: on a smaller one a fine texture blurs to an even grey that may paint nothing. */
        const val PAGE_WIDTH = CanvasRasterResolution.BASELINE_DRAWING_WIDTH
        const val PAGE_HEIGHT = PAGE_WIDTH / 2
        const val PROBE_STRIPE = 64
        const val MINIMUM_SIZE = 8f
        const val MAXIMUM_SIZE = 400f
        const val STROKE_STEPS = 20
        const val STEP_MILLIS = 16L
        const val PEN_TILT = .6f
        const val PROBE_LAYER = "import-render-probe"
        const val PROBE_TIMEOUT_SECONDS = 5L
    }
}
