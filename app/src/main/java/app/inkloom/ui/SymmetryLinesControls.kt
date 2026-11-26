package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.SymmetryLines
import kotlin.math.roundToInt

/** The symmetry ruler's line count and rotation-only switch, with where changes go. */
internal class SymmetryLinesSetting(
    val lines: Int = 6,
    val rotationOnly: Boolean = false,
    val onChange: (lines: Int, rotationOnly: Boolean) -> Unit = { _, _ -> },
)

@Composable
internal fun SymmetryLinesControls(setting: SymmetryLinesSetting) {
    Column(Modifier.width(260.dp).padding(horizontal = 12.dp)) {
        StudioSliderRow(tr("Lines", "线数"), setting.lines.toFloat(), SymmetryLines.MIN.toFloat()..SymmetryLines.MAX.toFloat(),
            { setting.onChange(SymmetryLines.clamp(it.roundToInt()), setting.rotationOnly) }, labelWidth = 72.dp)
        StudioCheckRow(tr("Rotation only", "仅旋转"), setting.rotationOnly, { setting.onChange(setting.lines, it) })
    }
}
