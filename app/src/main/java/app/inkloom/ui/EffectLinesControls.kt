package app.inkloom.ui

import androidx.compose.runtime.Composable
import app.inkloom.document.EffectLineKind
import app.inkloom.document.EffectLines
import app.inkloom.document.LayerGenerator
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** Settings of a focus, speed or flash lines layer; the colour row stays with the dialog. */
@Composable
internal fun EffectLinesControls(current: LayerGenerator.EffectLines, language: UiLanguage, onChange: (LayerGenerator.EffectLines) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioSegmented(listOf(tr("Focus", "集中线"), tr("Speed", "速度线"), tr("Flash", "闪光")),
        EffectLineKind.entries.indexOf(current.kind), { onChange(current.copy(kind = EffectLineKind.entries[it])) }, label = tr("Kind", "类型"))
    StudioSliderRow(tr("Count", "数量"), current.count.toFloat(), 4f..EffectLines.MAX_COUNT.toFloat() / 2f,
        { onChange(current.copy(count = it.roundToInt())) })
    StudioSliderRow(tr("Thickness", "粗细"), current.thickness, 1f..60f, { onChange(current.copy(thickness = it)) }, unit = "px")
    StudioSliderRow(tr("Length jitter", "长度随机"), current.lengthJitter * 100f, 0f..100f, { onChange(current.copy(lengthJitter = it / 100f)) }, unit = "%")
    if (current.kind == EffectLineKind.SPEED) {
        StudioSliderRow(tr("Angle", "角度"), current.angleDegrees, -180f..180f, { onChange(current.copy(angleDegrees = it)) }, unit = "°")
    } else {
        StudioSliderRow(tr("Center X", "中心 X"), current.centerX * 100f, 0f..100f, { onChange(current.copy(centerX = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Center Y", "中心 Y"), current.centerY * 100f, 0f..100f, { onChange(current.copy(centerY = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Inner width", "内圈宽"), current.innerWidth * 100f, 0f..150f, { onChange(current.copy(innerWidth = it / 100f)) }, unit = "%")
        StudioSliderRow(tr("Inner height", "内圈高"), current.innerHeight * 100f, 0f..150f, { onChange(current.copy(innerHeight = it / 100f)) }, unit = "%")
    }
    StudioSliderRow(tr("Seed", "随机种子"), current.seed.toFloat(), 0f..999f, { onChange(current.copy(seed = it.roundToInt())) })
}
