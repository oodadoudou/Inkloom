package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.CanvasGuideState
import app.inkloom.document.GridOrigin
import app.inkloom.settings.AppSettings
import app.inkloom.settings.viewSnapSettings
import app.inkloom.settings.withViewSnap
import java.util.Locale

/** View > Grid/Ruler bar settings: gap, divisions and origin; each change shows at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GridSettingsDialog(settings: AppSettings, onChange: (AppSettings) -> Unit, onDismiss: () -> Unit) {
    val view = settings.viewSnapSettings
    StudioDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = onDismiss) { Text(tr("OK", "确定")) } },
        title = { Text(tr("Grid/Ruler bar settings", "网格/标尺栏设置")) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GridNumberField(tr("Gap", "间隔"), settings.gridSpacing, "px", CanvasGuideState.MIN_GAP..CanvasGuideState.MAX_GAP) { gap ->
                    onChange(settings.withViewSnap { it }.copy(gridSpacing = gap))
                }
                GridNumberField(tr("Divisions", "分割数"), view.gridDivisions.toFloat(), "", 1f..CanvasGuideState.MAX_DIVISIONS.toFloat(), whole = true) { count ->
                    onChange(settings.withViewSnap { it.copy(gridDivisions = count.toInt()) })
                }
                Text(tr("Origin", "原点"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GridOrigin.entries.forEach { origin ->
                        StudioFilterChip(selected = view.gridOrigin == origin, onClick = { onChange(settings.withViewSnap { it.copy(gridOrigin = origin) }) },
                            label = { Text(originLabel(origin)) })
                    }
                }
                GridNumberField("X", view.originX, "px", -CanvasGuideState.MAX_GAP * 10f..CanvasGuideState.MAX_GAP * 10f, signed = true) { x ->
                    onChange(settings.withViewSnap { it.copy(originX = x) })
                }
                GridNumberField("Y", view.originY, "px", -CanvasGuideState.MAX_GAP * 10f..CanvasGuideState.MAX_GAP * 10f, signed = true) { y ->
                    onChange(settings.withViewSnap { it.copy(originY = y) })
                }
            }
        })
}

@Composable
private fun originLabel(origin: GridOrigin): String = when (origin) {
    GridOrigin.TOP_LEFT -> tr("Top left", "左上")
    GridOrigin.TOP_RIGHT -> tr("Top right", "右上")
    GridOrigin.BOTTOM_LEFT -> tr("Bottom left", "左下")
    GridOrigin.BOTTOM_RIGHT -> tr("Bottom right", "右下")
    GridOrigin.CENTER -> tr("Center", "中心")
}

/** A bordered number field; only values inside [range] are taken. */
@Composable
internal fun GridNumberField(
    label: String, value: Float, unit: String, range: ClosedFloatingPointRange<Float>,
    whole: Boolean = false, signed: Boolean = false,
    /** A length in page pixels, shown in Preferences > Ruler/Unit's Unit of length. */
    length: Boolean = unit == DisplayUnits.PX, onValue: (Float) -> Unit,
) {
    val scale = if (length) DisplayUnits.lengthScale() else 1f
    val wholeShown = whole && scale == 1f
    var text by remember(label, scale) { mutableStateOf(format(value * scale, wholeShown)) }
    // A value changed elsewhere, as by a bar over the field, shows here too; what is being typed stays as typed.
    androidx.compose.runtime.LaunchedEffect(value) {
        val typed = text.toFloatOrNull()?.div(scale)
        if (typed == null || kotlin.math.abs(typed - value) > (if (whole) .5f else .05f)) text = format(value * scale, wholeShown)
    }
    StudioOutlinedTextField(text, { next ->
        text = next.filterIndexed { i, c -> c.isDigit() || (!wholeShown && c == '.') || (signed && c == '-' && i == 0) }.take(8)
        text.toFloatOrNull()?.let { it / scale }?.let { if (whole) kotlin.math.round(it) else it }?.takeIf { it.isFinite() && it in range }?.let(onValue)
    }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) },
        suffix = if (unit.isEmpty()) null else ({ Text(if (length) DisplayUnits.lengthUnit() else unit) }),
        inlineLabelWidth = 72.dp)
}

private fun format(value: Float, whole: Boolean): String =
    if (whole || value % 1f == 0f) value.toInt().toString() else String.format(Locale.ROOT, "%.1f", value)
