package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import kotlin.math.roundToInt

/**
 * What CSP's Information palette shows of the canvas, in canvas pixels: where the pointer is,
 * how large the selection is, and the angle of the transform in progress. Null where there is none.
 */
internal data class CanvasInformation(
    val pointerX: Int? = null,
    val pointerY: Int? = null,
    val selectionWidth: Int? = null,
    val selectionHeight: Int? = null,
    val angle: Float? = null,
) {
    companion object {
        /**
         * From the canvas's own measures: the pointer and the selection's bounds as fractions of
         * the page, the page size in pixels, and the transform's angle in degrees.
         */
        fun of(pointer: Pair<Float, Float>?, selection: FloatArray?, pageWidth: Int, pageHeight: Int, angle: Float?): CanvasInformation {
            val inside = pointer?.takeIf { (x, y) -> x in 0f..1f && y in 0f..1f && pageWidth > 0 && pageHeight > 0 }
            val size = selection?.takeIf { it.size == 4 && it[2] > it[0] && it[3] > it[1] }
            return CanvasInformation(
                pointerX = inside?.let { (it.first * pageWidth).toInt().coerceAtMost(pageWidth - 1) },
                pointerY = inside?.let { (it.second * pageHeight).toInt().coerceAtMost(pageHeight - 1) },
                selectionWidth = size?.let { ((it[2] - it[0]) * pageWidth).roundToInt() },
                selectionHeight = size?.let { ((it[3] - it[1]) * pageHeight).roundToInt() },
                // Shown from -180 to 180, as the transform's own angle field.
                angle = angle?.let { ((it % 360f) + 540f) % 360f - 180f },
            )
        }
    }
}

/** CSP's Information palette: pointer X and Y, selection W and H, and the transform angle, live. */
@Composable
internal fun InformationPanel(modifier: Modifier = Modifier) {
    val bridge = LocalEditorBridge.current ?: return
    var information by remember { mutableStateOf(CanvasInformation()) }
    // Polled while the palette is open; waiting on every frame kept the screen redrawing at full rate.
    LaunchedEffect(bridge) {
        while (true) {
            bridge.canvas?.information()?.let { if (it != information) information = it }
            kotlinx.coroutines.delay(INFORMATION_POLL_MS)
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        InformationRow("X", information.pointerX?.toString(), "Y", information.pointerY?.toString())
        InformationRow("W", information.selectionWidth?.toString(), "H", information.selectionHeight?.toString())
        InformationRow("∠", information.angle?.let { "%.1f°".format(it) }, null, null)
    }
}

@Composable
private fun InformationRow(first: String, firstValue: String?, second: String?, secondValue: String?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(first, color = MutedInk, fontSize = 12.sp)
        Text(firstValue ?: "–", Modifier.weight(1f), color = Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
        if (second != null) {
            Text(second, color = MutedInk, fontSize = 12.sp)
            Text(secondValue ?: "–", Modifier.weight(1f), color = Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
        }
    }
}

private const val INFORMATION_POLL_MS = 50L
