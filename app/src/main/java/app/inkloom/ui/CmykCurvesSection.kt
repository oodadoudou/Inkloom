package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.color.CmykToneCurves
import app.inkloom.document.AdjustmentCurvePoint
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** CSP's Tonal correction in the colour profile preview: a tone curve for C, M, Y or K. */
@Composable
internal fun CmykCurvesSection(curves: List<List<AdjustmentCurvePoint>>?, language: UiLanguage, onChange: (List<List<AdjustmentCurvePoint>>?) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var channel by remember { mutableIntStateOf(0) }
    val current = curves?.takeIf { it.size == 4 } ?: List(4) { CmykToneCurves.IDENTITY }
    StudioSection(tr("Tonal correction", "色调补偿"))
    StudioSegmented(listOf("C", "M", "Y", "K"), channel, { channel = it })
    AdjustmentCurveEditor(current[channel], smooth = false, onChange = { points ->
        onChange(CmykToneCurves.normalized(current.mapIndexed { i, old -> if (i == channel) points else old }))
    }, onSmooth = {})
    if (curves != null) StudioButton(tr("Reset", "重置"), { onChange(null) })
}
