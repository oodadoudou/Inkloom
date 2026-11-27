package app.inkloom.ui

import android.graphics.Color as AndroidColor
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.inkloom.document.PressureCalibrationFit
import app.inkloom.document.PressureFit
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

private val PadShape = RoundedCornerShape(8.dp)

/** Raw stylus pressures drawn on the test pad, kept for Adjust by drawing. */
internal class PressureSamples {
    private var values = FloatArray(0)
    var count by mutableIntStateOf(0)
        private set

    fun add(event: MotionEvent) {
        if (event.actionMasked != MotionEvent.ACTION_DOWN && event.actionMasked != MotionEvent.ACTION_MOVE) return
        val added = FloatArray(event.historySize + 1) { i -> if (i < event.historySize) event.getHistoricalPressure(0, i) else event.getPressure(0) }
        values = (values + added).takeLast(MAXIMUM).toFloatArray()
        count = values.size
    }

    fun snapshot(): FloatArray = values.copyOf()

    fun clear() { values = FloatArray(0); count = 0 }

    private companion object { const val MAXIMUM = 4_000 }
}

/**
 * An isolated production canvas: no notebook callbacks, undo journal or document persistence.
 * [onFit] receives CSP's Adjust by drawing: onset, full point and curve fitted to the strokes drawn here.
 */
@Composable
internal fun PressureScratchpad(settings: AppSettings, onFit: (PressureFit) -> Unit) {
    var reset by remember { mutableIntStateOf(0) }
    val samples = remember { PressureSamples() }
    val label = tr("Pressure test pad", "压感试画板")
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = MutedInk, fontSize = 12.sp)
            StudioButton(tr("Adjust by drawing", "按笔迹调整"), enabled = samples.count >= PressureCalibrationFit.MINIMUM_SAMPLES, onClick = {
                PressureCalibrationFit.fit(samples.snapshot(), settings.pressureSensitivity)?.let(onFit)
            })
            IconButton(onClick = { samples.clear(); reset++ }, modifier = Modifier.size(32.dp)) {
                Icon(InkloomIcons.ClearAll, tr("Clear test pad", "清空试画板"), Modifier.size(17.dp), tint = MutedInk)
            }
        }
        key(reset) {
            AndroidView(
                factory = { context ->
                    InkCanvasView(context).apply {
                        contentDescription = label
                        setBackgroundColor(AndroidColor.WHITE)
                        activeLayerId = "pressure-test"
                        layerOrder = listOf(activeLayerId)
                        addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                            val w = right - left
                            val h = bottom - top
                            if (w > 0 && h > 0 && (w != oldRight - oldLeft || h != oldBottom - oldTop)) {
                                setRasterLayerSurfaces(mapOf(activeLayerId to PixelTileSurface(w, h)))
                            }
                        }
                        // A stylus owns the scratchpad; fingers can continue scrolling settings.
                        setOnTouchListener { _, event ->
                            val stylus = event.getToolType(0) in listOf(MotionEvent.TOOL_TYPE_STYLUS, MotionEvent.TOOL_TYPE_ERASER)
                            if (stylus) {
                                parent?.requestDisallowInterceptTouchEvent(true)
                                samples.add(event)
                            }
                            !stylus
                        }
                    }
                },
                update = { view ->
                    view.applyBrushConfiguration(EditorTool.PEN, settings.copy(fingerDrawing = false),
                        null, 28f * view.resources.displayMetrics.density, 1f, AndroidColor.rgb(35, 44, 38), EraserPreset.NORMAL_FREE)
                },
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().height(180.dp)
                    .clip(PadShape).background(Color.White)
                    .border(1.dp, OutlineSoft, PadShape),
            )
        }
    }
}
