package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.inkloom.engine.v5.tools.LineExtractionParameters
import app.inkloom.engine.v5.tools.RasterLineExtraction
import app.inkloom.settings.RasterFilterPreset
import kotlin.math.roundToInt

/** The line settings shared by Extract lines and LT conversion. */
@Composable
internal fun LineExtractionRows(value: LineExtractionParameters, onChange: (LineExtractionParameters) -> Unit) {
    fun percent(v: Float) = "${v.roundToInt()}%"
    Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        PropertyBar(tr("Edge", "边缘强度"), value.edge, 0f..100f, { onChange(value.copy(edge = it.roundToInt().toFloat())) }, {}, ::percent)
        PropertyBar(tr("Threshold", "阈值"), value.threshold, 0f..100f, { onChange(value.copy(threshold = it.roundToInt().toFloat())) }, {}, ::percent)
        PropertyBar(tr("Line width", "线宽"), value.width, 1f..RasterLineExtraction.MAX_WIDTH,
            { onChange(value.copy(width = (it * 2f).roundToInt() / 2f)) }, {}, { "${(it * 2f).roundToInt() / 2f} px" })
        PropertyBar(tr("Remove noise", "去除噪点"), value.noise.toFloat(), 0f..RasterLineExtraction.MAX_NOISE.toFloat(),
            { onChange(value.copy(noise = it.roundToInt())) }, {}, { "${it.roundToInt()} px" })
        PropertyBar(tr("Black fill", "黑色填充"), value.blackFill, 0f..100f, { onChange(value.copy(blackFill = it.roundToInt().toFloat())) }, {}, ::percent)
    }
}

/** Filter > Line art > Extract lines in the filter window. */
@Composable
internal fun ExtractLinesControls(state: RasterFilterPreset, onState: (RasterFilterPreset) -> Unit,
    tr: (String, String) -> String, onPickColor: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        LineExtractionRows(state.lineExtraction()) { p ->
            onState(state.copy(extractEdge = p.edge, extractThreshold = p.threshold, extractWidth = p.width,
                extractNoise = p.noise.toFloat(), extractBlack = p.blackFill))
        }
        StudioButton(tr("Color", "颜色"), onPickColor) {
            Box(Modifier.size(14.dp).background(Color(state.colorArgb or 0xFF000000.toInt())))
        }
    }
}
