package app.inkloom.importer

import android.os.Looper
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.document.BrushCurvePoint
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The check every imported brush passes before it joins the library: it refuses only a brush that cannot paint. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class ProductionBrushRenderProbeTest {
    private val pencil = SystemBrushCatalog.brushes.first { it.id == "system-everyday-pencil" }

    @Test fun aBrushThatPaintsOnlyUnderFullPressureIsNotRefused() {
        assertEquals(BrushRenderProbeResult.Succeeded, probe(pencilWithOpacityCurve(0f to 0f, .8f to 0f, 1f to 1f)))
    }

    @Test fun aBrushThatLaysNothingIsRefused() {
        assertTrue(probe(pencilWithOpacityCurve(0f to 0f, 1f to 0f)) is BrushRenderProbeResult.Failed)
    }

    private fun pencilWithOpacityCurve(vararg points: Pair<Float, Float>): ImportedBrush {
        val preset = BrushPresetV5Import.requirePreset(pencil)
        val pressure = preset.dynamics.pressure.copy(depositionEnabled = true, depositionMinimum = 0f,
            depositionCurve = points.map { (x, y) -> BrushCurvePoint(x, y) })
        return pencil.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(dynamics = preset.dynamics.copy(pressure = pressure))))
    }

    private fun probe(brush: ImportedBrush): BrushRenderProbeResult {
        val pool = Executors.newSingleThreadExecutor()
        try {
            val job = pool.submit(Callable { ProductionBrushRenderProbe(RuntimeEnvironment.getApplication()).probe(brush) })
            while (!job.isDone) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(1) }
            return job.get()
        } finally {
            pool.shutdown()
        }
    }
}
