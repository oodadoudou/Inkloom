package app.inkloom.ui

import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Small pictures of a page or a layer (layer thumbnails, the navigator, page previews) read every
 * tile of what they show. While the canvas is putting a page together they wait for it, so a
 * freshly opened file's tiles are read once and the canvas gets the processor and memory; then at
 * most two are drawn at a time.
 */
internal object PagePreviews {
    private val composing = MutableStateFlow(0)
    private val drawing = Dispatchers.IO.limitedParallelism(2)

    fun compositeStarted() = composing.update { it + 1 }
    fun compositeFinished() = composing.update { (it - 1).coerceAtLeast(0) }

    /** Draws [render] once the canvas is not putting a page together. Call from a composition's coroutine. */
    suspend fun <T> draw(render: () -> T): T {
        // The canvas decides in its first frame whether the page needs putting together.
        withFrameNanos {}
        withFrameNanos {}
        composing.first { it == 0 }
        return withContext(drawing) { render() }
    }
}
