package app.inkloom.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.RasterCenterlineTrace
import app.inkloom.document.VectorFrame
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A layer's published pixels and the vector frame to trace them in, at the frame's size. */
internal class VectorTraceSource(private val snapshot: PixelTileSurfaceSnapshot, val frame: VectorFrame) {
    /** Unpremultiplied ARGB pixels at the frame's size; safe off the main thread. */
    fun pixels(): IntArray {
        val bitmap = PixelTileBitmapAdapter.render(snapshot, targetWidth = frame.width, targetHeight = frame.height)
        val pixels = IntArray(frame.width * frame.height)
        try { bitmap.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height) } finally { bitmap.recycle() }
        return pixels
    }
}

/**
 * CSP's Convert layer > Vector: traces a raster layer's line art into a new vector layer above
 * it and hides the original, which stays as it was.
 */
internal class VectorLayerConversion(private val scope: CoroutineScope, private val context: Context, private val language: () -> UiLanguage) {
    private var running: Job? = null

    /**
     * Traces [sourceId] into a new vector layer above it with [settings] (lines no wider than the
     * maximum line width) and [style]; afterwards [hideSource] runs when the original is kept,
     * [removeSource] when it is not (CSP's Keep original layer).
     */
    fun convert(view: InkCanvasView, sourceId: String, hideSource: () -> Unit, settings: VectorConversionSettings = VectorConversionSettings(),
                style: app.inkloom.document.LayerStyle? = null, keepOriginal: Boolean = true, removeSource: () -> Unit = {}) {
        if (running?.isActive == true) return
        val create = view.onVectorLayerCreationRequested
        val source = view.vectorTraceSource(sourceId, MAXIMUM_DIMENSION)
        if (create == null || source == null) { toast("This layer cannot be converted", "此图层无法转换"); return }
        running = scope.launch {
            val traced = withContext(Dispatchers.Default) {
                val lines = RasterCenterlineTrace.trace(source.pixels(), source.frame, settings.trace()) { !isActive }
                lines.copy(strokes = lines.strokes.map { it.copy(diameter = it.diameter.coerceAtMost(settings.maximumLineWidth)) })
            }
            if (traced.strokes.isEmpty()) { toast("No lines found", "没有找到线条"); return@launch }
            val before = view.activeLayerId
            view.pendingLayerStyle = style?.let { it::applied }
            create(sourceId)
            val filled = withTimeoutOrNull(CREATION_TIMEOUT_MS) {
                while (true) {
                    val id = view.activeLayerId
                    val created = id != sourceId && id != before && view.vectorContent(id)?.strokes?.isEmpty() == true
                    if (created && view.editVectorLayer(id) { _, _ -> traced }) break
                    delay(POLL_MS)
                }
                true
            } == true
            if (!filled) toast("Could not create the vector layer", "无法新建矢量图层")
            else if (keepOriginal) hideSource() else removeSource()
        }
    }

    private fun toast(en: String, zh: String) = Toast.makeText(context, language().text(en, zh), Toast.LENGTH_SHORT).show()

    private companion object {
        /** Larger layers are traced at this many pixels across, which keeps tracing quick. */
        const val MAXIMUM_DIMENSION = 2048
        const val CREATION_TIMEOUT_MS = 15_000L
        const val POLL_MS = 16L
    }
}

@Composable
internal fun rememberVectorLayerConversion(language: UiLanguage): VectorLayerConversion {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentLanguage = rememberUpdatedState(language)
    return remember(scope, context) { VectorLayerConversion(scope, context) { currentLanguage.value } }
}
