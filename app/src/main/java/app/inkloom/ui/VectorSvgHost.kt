package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.VectorSvg
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** File > Import vector (SVG) and Export vector layer as SVG, asked for by menus and commands. */
internal object VectorSvgState {
    var importRequests by mutableIntStateOf(0)
    var exportRequests by mutableIntStateOf(0)
}

private const val MAX_SVG_BYTES = 20 * 1024 * 1024

/**
 * CSP's vector SVG import and export. Import reads the file's lines onto a new vector layer above
 * the editing one; export writes the editing vector layer's lines.
 */
@Composable
internal fun VectorSvgHost(canvas: InkCanvasView?, pageWidth: Float, pageHeight: Float, title: String, language: UiLanguage) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val view by rememberUpdatedState(canvas)
    fun say(en: String, zh: String) = Toast.makeText(context, language.text(en, zh), Toast.LENGTH_SHORT).show()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val strokes = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(64 * 1024)
                        while (out.size() <= MAX_SVG_BYTES) { val read = input.read(buffer); if (read < 0) break; out.write(buffer, 0, read) }
                        out.toByteArray()
                    } ?: error("Could not open the file")
                    require(bytes.size <= MAX_SVG_BYTES) { "The SVG file is larger than 20 MB" }
                    VectorSvg.import(bytes.decodeToString(), pageWidth, pageHeight)
                }
            }.getOrElse { say(it.message ?: "Could not read this SVG", "无法读取此 SVG"); return@launch }
            if (strokes.isEmpty()) return@launch say("This SVG has no lines.", "此 SVG 没有线条。")
            val target = view ?: return@launch
            val before = target.activeLayerId
            target.onVectorLayerCreationRequested?.invoke(before) ?: return@launch
            withTimeoutOrNull(5_000) { while (view?.activeLayerId == before || view?.vectorContent() == null) delay(16) }
                ?: return@launch say("Could not make a vector layer.", "无法新建矢量图层。")
            withTimeoutOrNull(5_000) { while (view?.selectionLayerTransferPending == true) delay(16) }
            if (view?.editVectorLayer { content, _ -> content.copy(strokes = content.strokes + strokes) } != true)
                say("Could not import the lines.", "无法导入线条。")
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val content = view?.vectorContent() ?: return@rememberLauncherForActivityResult
        val svg = VectorSvg.export(content, pageWidth, pageHeight)
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(svg.toByteArray()) } ?: error("") } }
                .onSuccess { say("Exported ${content.strokes.size} lines", "已导出 ${content.strokes.size} 条线") }
                .onFailure { say("Could not write the SVG file.", "无法写入 SVG 文件。") }
        }
    }
    LaunchedEffect(VectorSvgState.importRequests) {
        if (VectorSvgState.importRequests > 0) importer.launch(arrayOf("image/svg+xml", "text/xml", "application/xml", "*/*"))
    }
    LaunchedEffect(VectorSvgState.exportRequests) {
        if (VectorSvgState.exportRequests == 0) return@LaunchedEffect
        if (view?.vectorContent() == null) say("Choose a vector layer.", "请选择矢量图层。")
        else exporter.launch("${title.ifBlank { "Vector" }}.svg")
    }
}
