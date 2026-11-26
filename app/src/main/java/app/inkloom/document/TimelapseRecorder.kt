package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * CSP's timelapse recording: after committed edits to a file that records, the edited page is
 * rendered small and saved as the next JPEG frame. Frames are taken on one background thread, at
 * most once a second per file, and only one small render is held at a time.
 */
class TimelapseRecorder(
    val frames: TimelapseFrames,
    private val scope: CoroutineScope,
    /** The page as it is now, or null when the file or page is gone or no longer records. */
    private val page: (documentId: String, pageId: String) -> InkPage?,
    private val render: (InkPage, Int) -> Bitmap,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val throttles = ConcurrentHashMap<String, TimelapseThrottle>()
    private val lastPages = ConcurrentHashMap<String, String>()

    /** An edit to [pageId] was committed; a frame follows when the throttle allows. */
    fun onCommit(documentId: String, pageId: String) {
        lastPages[documentId] = pageId
        val throttle = throttles.getOrPut(documentId) { TimelapseThrottle(INTERVAL_MILLIS) }
        val wait = throttle.request(clock()) ?: return
        scope.launch(worker) {
            delay(wait)
            // A frame that cannot be taken is skipped; recording must never disturb drawing.
            try { runCatching { capture(documentId) }.onFailure { android.util.Log.w("Inkloom", "Timelapse frame skipped", it) } }
            finally { throttle.captured(clock()) }
        }
    }

    /** Drops the recording of a deleted file or one the user cleared. */
    fun delete(documentId: String): Boolean {
        throttles.remove(documentId); lastPages.remove(documentId)
        return frames.delete(documentId)
    }

    private fun capture(documentId: String) {
        val current = lastPages[documentId]?.let { page(documentId, it) } ?: return
        val width = TimelapsePlans.frameWidth(PageCropTransform.visibleWidth(current), PageCropTransform.visibleHeight(current))
        val rendered = render(current, width)
        try {
            val target = frames.nextFrame(documentId)
            val temporary = File(target.parentFile, "${target.name}.part")
            val frame = opaque(rendered)
            try { temporary.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) } } finally { frame.recycle() }
            if (!temporary.renameTo(target)) temporary.delete()
        } finally { rendered.recycle() }
    }

    /** JPEG has no transparency: transparent paper shows white, as in the video. */
    private fun opaque(source: Bitmap): Bitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {
        it.eraseColor(Color.WHITE)
        Canvas(it).drawBitmap(source, 0f, 0f, null)
    }

    private companion object {
        const val INTERVAL_MILLIS = 1_000L
        const val JPEG_QUALITY = 82
    }
}
