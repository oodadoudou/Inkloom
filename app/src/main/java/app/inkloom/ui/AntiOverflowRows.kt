package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.brushpresetv5.AntiOverflowScaling
import app.inkloom.brushpresetv5.AntiOverflowSettings
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.EraseSettings
import kotlin.math.round

/**
 * CSP's Anti-overflow rows in a painting brush's Tool property, and Erase on all layers in an
 * eraser's. Each finished change hands the whole new preset to [onPreset].
 */
@Composable
internal fun AntiOverflowRows(preset: BrushPresetV5, onPreset: (BrushPresetV5) -> Unit) {
    if (preset.output == BrushOutput.ERASE) {
        val erase = preset.erase ?: EraseSettings()
        PropertySwitch(tr("Erase all layers", "擦除所有图层"), erase.allLayers, onChecked = { onPreset(preset.copy(erase = erase.copy(allLayers = it))) })
        VectorEraserRows(erase) { onPreset(preset.copy(erase = it)) }
    }
    val settings = preset.antiOverflow ?: AntiOverflowSettings()
    fun set(next: AntiOverflowSettings) = onPreset(preset.copy(antiOverflow = next))
    PropertySwitch(tr("Stop at reference lines", "不超出参照线"), settings.enabled, onChecked = { set(settings.copy(enabled = it)) })
    if (!settings.enabled) return
    PropertySwitch(tr("Up to vector centre", "到矢量中心线"), settings.vectorPath, onChecked = { set(settings.copy(vectorPath = it)) })
    var margin by remember(settings.colorMargin) { mutableFloatStateOf(settings.colorMargin * 100f) }
    PropertyBar(tr("Color margin", "颜色误差"), margin, 0f..100f, { margin = it },
        { set(settings.copy(colorMargin = (round(margin) / 100f).coerceIn(0f, 1f))) }, { "${round(it).toInt()}%" })
    PropertySwitch(tr("Area scaling", "区域缩放"), settings.areaScaling, onChecked = { set(settings.copy(areaScaling = it)) })
    if (!settings.areaScaling) return
    var pixels by remember(settings.areaScalingPixels) { mutableFloatStateOf(settings.areaScalingPixels) }
    PropertyBar(tr("Scaling", "缩放量"), pixels, -SCALING_RANGE..SCALING_RANGE, { pixels = round(it) },
        { set(settings.copy(areaScalingPixels = pixels)) }, { "${round(it).toInt()} px" }, step = 1f)
    val modes = AntiOverflowScaling.entries
    PropertyChoice(tr("Scaling mode", "缩放方式"), modes.map { mode ->
        when (mode) {
            AntiOverflowScaling.ROUND -> tr("Round", "圆形")
            AntiOverflowScaling.RECTANGLE -> tr("Rectangle", "矩形")
            AntiOverflowScaling.DARKEST -> tr("To darkest pixel", "到最暗处")
        }
    }, modes.indexOf(settings.scalingMode), onSelect = { set(settings.copy(scalingMode = modes[it])) })
}

private const val SCALING_RANGE = 20f

/** CSP's Vector eraser for an eraser sub tool: on (with its mode) or off, which follows the app-wide mode. */
@androidx.compose.runtime.Composable
private fun VectorEraserRows(erase: EraseSettings, onErase: (EraseSettings) -> Unit) {
    PropertySwitch(tr("Vector eraser", "矢量橡皮擦"), erase.vector != null, onChecked = { on ->
        onErase(erase.copy(vector = if (on) app.inkloom.brushpresetv5.VectorEraseKind.TOUCHED_AREA else null))
    })
    val kind = erase.vector ?: return
    val kinds = app.inkloom.brushpresetv5.VectorEraseKind.entries
    PropertyChoice(tr("Vector eraser", "矢量橡皮擦"), kinds.map {
        when (it) {
            app.inkloom.brushpresetv5.VectorEraseKind.TOUCHED_AREA -> tr("Erase touched area", "擦除接触部分")
            app.inkloom.brushpresetv5.VectorEraseKind.UP_TO_INTERSECTION -> tr("Erase up to intersection", "擦除到交点")
            app.inkloom.brushpresetv5.VectorEraseKind.WHOLE_LINE -> tr("Erase whole line", "擦除整条线")
        }
    }, kinds.indexOf(kind), onSelect = { onErase(erase.copy(vector = kinds[it])) })
    if (kind == app.inkloom.brushpresetv5.VectorEraseKind.UP_TO_INTERSECTION)
        PropertySwitch(tr("Refer all layers", "参照所有图层"), erase.referAllLayers, onChecked = { onErase(erase.copy(referAllLayers = it)) })
}
