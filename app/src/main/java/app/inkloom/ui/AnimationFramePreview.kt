package app.inkloom.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationClock
import app.inkloom.document.AnimationFrameRenderer
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.FrameState
import app.inkloom.document.InkPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PREVIEW_CACHE = 48
private const val PRERENDER_BYTES = 256L * 1024 * 1024

/**
 * The whole page at [frame] of [clip], as exports render it: cels on the page clock, keyframed
 * layers moved, framed by the camera. The last frame stays up while the next one renders.
 */
@Composable
internal fun AnimationFramePreview(page: InkPage, clip: String, frame: Int, assets: DocumentAssetService, label: String,
                                   /** CSP's Render before starting playback: while [AnimationPlayState.preparing], [frames] render first. */
                                   play: AnimationPlayState? = null, frames: IntRange = IntRange.EMPTY) {
    val width = PlaybackQuality.previewWidth(page, LocalCanvasPreferences.current.animation.menu.prioritizeQuality)
    // Frames rendered before playback stay cached, as many as fit a memory budget.
    val keep = maxOf(PREVIEW_CACHE, minOf(frames.count(), (PRERENDER_BYTES / (width.toLong() * width * 4L)).toInt()))
    val limit = remember { intArrayOf(PREVIEW_CACHE) }.also { it[0] = keep }
    val cache = remember(page, width) {
        object : LinkedHashMap<FrameState, Bitmap>(16, .75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FrameState, Bitmap>?) = size > limit[0]
        }
    }
    // CSP's Render 2D camera off: playback shows the page unframed.
    fun stateAt(at: Int) = AnimationClock.stateAt(page, clip, at).let { if (page.transport.renderCamera) it else it.copy(camera = null) }
    val state = stateAt(frame)
    val preparing = play?.preparing == true
    androidx.compose.runtime.LaunchedEffect(preparing, cache) {
        if (!preparing) return@LaunchedEffect
        try {
            withContext(Dispatchers.IO) {
                frames.take(keep).forEach { at -> val s = stateAt(at); if (cache[s] == null) cache[s] = AnimationFrameRenderer.bitmap(assets, page, s, width) }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (failure: Exception) { android.util.Log.w("AnimationFramePreview", "Frames did not render before playback", failure) }
        play?.preparing = false
    }
    val shown by produceState<Bitmap?>(null, page, state) {
        value = cache[state] ?: try {
            withContext(Dispatchers.IO) {
                AnimationFrameRenderer.bitmap(assets, page, state, width)
            }.also { cache[state] = it }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
        } catch (failure: Exception) { android.util.Log.w("AnimationFramePreview", "Frame $frame did not render", failure); value }
    }
    Box(Modifier.fillMaxWidth().height(220.dp).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outline)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        shown?.let {
            Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit,
                filterQuality = if (page.pixelArt) FilterQuality.None else FilterQuality.Low)
        }
    }
}
