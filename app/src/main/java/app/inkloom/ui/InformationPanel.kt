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
    /** Canvas pixels per inch, for lengths in mm, cm and inches. */
    val pixelsPerInch: Float? = null,
) {
    /** CSP's L: the diagonal of the selection (or figure) being measured. */
    val diagonal: Int? get() = if (selectionWidth != null && selectionHeight != null)
        kotlin.math.hypot(selectionWidth.toDouble(), selectionHeight.toDouble()).roundToInt() else null

    /** [pixels] in [unit] (px, mm, cm or in), as the palette shows it. */
    fun length(pixels: Int?, unit: String): String? {
        pixels ?: return null
        val ppi = pixelsPerInch?.takeIf { it > 0f } ?: return pixels.toString()
        return when (unit) {
            "mm" -> "%.1f".format(java.util.Locale.ROOT, pixels / ppi * 25.4f)
            "cm" -> "%.2f".format(java.util.Locale.ROOT, pixels / ppi * 2.54f)
            "in" -> "%.2f".format(java.util.Locale.ROOT, pixels / ppi)
            else -> pixels.toString()
        }
    }

    companion object {
        /**
         * From the canvas's own measures: the pointer and the selection's bounds as fractions of
         * the page, the page size in pixels, and the transform's angle in degrees.
         */
        fun of(pointer: Pair<Float, Float>?, selection: FloatArray?, pageWidth: Int, pageHeight: Int, angle: Float?, pixelsPerInch: Float? = null): CanvasInformation {
            val inside = pointer?.takeIf { (x, y) -> x in 0f..1f && y in 0f..1f && pageWidth > 0 && pageHeight > 0 }
            val size = selection?.takeIf { it.size == 4 && it[2] > it[0] && it[3] > it[1] }
            return CanvasInformation(
                pointerX = inside?.let { (it.first * pageWidth).toInt().coerceAtMost(pageWidth - 1) },
                pointerY = inside?.let { (it.second * pageHeight).toInt().coerceAtMost(pageHeight - 1) },
                selectionWidth = size?.let { ((it[2] - it[0]) * pageWidth).roundToInt() },
                selectionHeight = size?.let { ((it[3] - it[1]) * pageHeight).roundToInt() },
                // Shown from -180 to 180, as the transform's own angle field.
                angle = angle?.let { ((it % 360f) + 540f) % 360f - 180f },
                pixelsPerInch = pixelsPerInch,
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
    val unit = LocalCanvasPreferences.current.informationUnit
    val context = androidx.compose.ui.platform.LocalContext.current
    var memory by remember { mutableStateOf(MemoryUse.now(context)) }
    var seconds by remember { mutableStateOf(0L) }
    val started = remember(bridge) { WorkTime.start(bridge) }
    LaunchedEffect(bridge) {
        while (true) {
            memory = MemoryUse.now(context)
            seconds = (android.os.SystemClock.elapsedRealtime() - started) / 1000
            kotlinx.coroutines.delay(1000)
        }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val units = listOf("px", "mm", "cm", "in")
        StudioSegmented(units, units.indexOf(unit).coerceAtLeast(0), { i ->
            bridge.changeSettings { s -> s.copy(canvasPreferences = app.inkloom.settings.CanvasPreferences.decode(s.canvasPreferences).copy(informationUnit = units[i]).encode()) }
        })
        InformationRow("X", information.length(information.pointerX, unit), "Y", information.length(information.pointerY, unit))
        InformationRow("W", information.length(information.selectionWidth, unit), "H", information.length(information.selectionHeight, unit))
        InformationRow("L", information.length(information.diagonal, unit), "∠", information.angle?.let { "%.1f°".format(it) })
        // CSP's memory use (the system's free memory and this app's) and work time.
        InformationRow(tr("App", "应用"), "${memory.appMb} MB", tr("Free", "可用"), "${memory.freeMb} MB")
        InformationRow(tr("Time", "时间"), "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60), null, null)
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

/** Memory in use by the app and free on the device, in MB. */
internal data class MemoryUse(val appMb: Long, val freeMb: Long) {
    companion object {
        fun now(context: android.content.Context): MemoryUse {
            val runtime = Runtime.getRuntime()
            val info = android.app.ActivityManager.MemoryInfo()
            (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.getMemoryInfo(info)
            return MemoryUse((runtime.totalMemory() - runtime.freeMemory()) / MB, info.availMem / MB)
        }
        private const val MB = 1024L * 1024L
    }
}

/** When this editing session began, for the palette's work time. */
private object WorkTime {
    private val starts = java.util.WeakHashMap<Any, Long>()
    @Synchronized fun start(session: Any): Long = starts.getOrPut(session) { android.os.SystemClock.elapsedRealtime() }
}
