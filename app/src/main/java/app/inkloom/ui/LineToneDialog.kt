package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import app.inkloom.document.LineToneSettings
import kotlin.math.roundToInt

/** CSP Layer > LT conversion: lines and tone layers from a layer or from the visible image. */
@Composable
internal fun LineToneDialog(busy: Boolean, onDismiss: () -> Unit, onApply: (LineToneSettings) -> Unit) {
    var value by remember { mutableStateOf(LineToneSettings()) }
    StudioDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(tr("LT conversion", "LT 转换")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()).testTag("line-tone-dialog"), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            PropertyChoice(tr("Source", "来源"), listOf(tr("Layer", "图层"), tr("Visible image", "可见画面")),
                if (value.visibleImage) 1 else 0, { value = value.copy(visibleImage = it == 1) })
            HorizontalDivider()
            LineExtractionRows(value.lines) { value = value.copy(lines = it) }
            HorizontalDivider()
            ToneRows(value) { value = it }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }, confirmButton = { TextButton({ onApply(value) }, enabled = !busy) { Text(tr("Convert", "转换")) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun ToneRows(value: LineToneSettings, onChange: (LineToneSettings) -> Unit) {
    val levels = listOf(tr("Off", "无")) + (1..LineToneSettings.MAX_TONE_LEVELS).map(Int::toString)
    PropertyChoice(tr("Tones", "网点层数"), levels, value.toneLevels, { onChange(value.copy(toneLevels = it)) })
    if (value.toneLevels == 0) return
    val tone = value.tone
    PropertyBar(tr("Frequency", "网线数"), tone.linesPerInch, 5f..120f,
        { onChange(value.copy(tone = tone.copy(linesPerInch = it.roundToInt().toFloat()))) }, {}, { "${it.roundToInt()} lpi" })
    PropertyBar(tr("Angle", "角度"), tone.angleDegrees, -90f..90f,
        { onChange(value.copy(tone = tone.copy(angleDegrees = it.roundToInt().toFloat()))) }, {}, { "${it.roundToInt()}°" })
    ToneDotOptions(ToneDotSettings(tone.dot, tone.offsetX, tone.offsetY, tone.noiseSize)) {
        onChange(value.copy(tone = tone.copy(dot = it.dot, offsetX = it.offsetX, offsetY = it.offsetY, noiseSize = it.noiseSize)))
    }
}
