package app.inkloom.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.ToneDensitySource
import app.inkloom.document.TonePosterize
import app.inkloom.document.TonePosterizeStep
import kotlin.math.roundToInt

/** CSP's Tone layer property: frequency, density source, reflect layer opacity, posterization, dot and angle. */
@Composable
internal fun LayerToneControls(tone: LayerToneEffect?, onChange: (LayerToneEffect?) -> Unit) {
    PropertySwitch(tr("Tone", "网点"), tone != null, { onChange(if (it) tone ?: ActiveCanvasPreferences.value.layerPropertyDefaults.toneOrDefault else null) })
    if (tone == null) return
    StudioSliderRow(tr("Frequency", "网点线数"), tone.linesPerInch, LayerPropertyEffects.MIN_LPI..LayerPropertyEffects.MAX_LPI,
        { onChange(tone.copy(linesPerInch = (it * 10f).roundToInt() / 10f)) }, unit = "lpi", decimals = 1)
    val sources = ToneDensitySource.entries
    StudioSegmented(listOf(tr("Image color", "使用图像颜色"), tr("Image brightness", "使用图像亮度")), sources.indexOf(tone.density),
        { onChange(tone.copy(density = sources[it])) }, label = tr("Density", "浓度"))
    PropertySwitch(tr("Reflect layer opacity", "反映图层的不透明度"), tone.reflectOpacity, { onChange(tone.copy(reflectOpacity = it)) })
    PropertySwitch(tr("Posterization", "色调分离"), tone.posterize != null,
        { onChange(tone.copy(posterize = if (it) tone.posterize ?: TonePosterize() else null)) })
    tone.posterize?.let { posterize -> PosterizeBands(posterize) { onChange(tone.copy(posterize = it)) } }
    ToneDotOptions(ToneDotSettings(tone.dot, tone.offsetX, tone.offsetY, tone.noiseSize)) {
        onChange(tone.copy(dot = it.dot, offsetX = it.offsetX, offsetY = it.offsetY, noiseSize = it.noiseSize))
    }
    StudioSliderRow(tr("Angle", "角度"), tone.angleDegrees, -90f..90f, { onChange(tone.copy(angleDegrees = it.roundToInt().toFloat())) }, unit = "°")
}

/** Each band: brightness below which it applies, and its dot density. */
@Composable
private fun PosterizeBands(posterize: TonePosterize, onChange: (TonePosterize) -> Unit) {
    val steps = posterize.normalized
    fun set(index: Int, step: TonePosterizeStep) = onChange(TonePosterize(steps.mapIndexed { i, it -> if (i == index) step else it }))
    steps.forEachIndexed { index, step ->
        StudioSliderRow("${tr("Below", "亮度低于")} ${index + 1}", step.threshold.toFloat(), 0f..255f, { set(index, step.copy(threshold = it.roundToInt())) })
        StudioSliderRow("${tr("Density", "浓度")} ${index + 1}", step.densityPercent.toFloat(), 0f..100f, { set(index, step.copy(densityPercent = it.roundToInt())) }, unit = "%")
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Bands", "层级"), Modifier.weight(1f))
        IconButton({ onChange(TonePosterize(steps.dropLast(1))) }, Modifier.size(36.dp), enabled = steps.size > 1) {
            Icon(InkloomIcons.Minus, tr("Remove band", "删除层级"), Modifier.size(18.dp))
        }
        IconButton({ val last = steps.lastOrNull(); onChange(TonePosterize(steps + TonePosterizeStep(((last?.threshold ?: 0) + 60).coerceAtMost(255),
            ((last?.densityPercent ?: 70) - 20).coerceAtLeast(0)))) }, Modifier.size(36.dp), enabled = steps.size < TonePosterize.MAX_STEPS) {
            Icon(InkloomIcons.Plus, tr("Add band", "添加层级"), Modifier.size(18.dp))
        }
    }
}
