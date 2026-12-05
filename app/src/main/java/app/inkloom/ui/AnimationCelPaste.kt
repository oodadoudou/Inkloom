package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.document.AnimationCelNavigation
import app.inkloom.document.InkPage
import app.inkloom.settings.CelPasteMethod
import kotlinx.coroutines.delay

/**
 * CSP's Preferences > Animation > How to paste to cels, Paste to new layer: an image pasted while
 * drawing in an animation folder goes on a new cel (put on the timeline as a new cel is), not on the
 * selected layer. The paste waits until the new cel is the layer being drawn in.
 */
internal object AnimationCelPaste {
    /** The paste waiting for its new cel: at the view's centre or not, and the layer drawn in before the cel was made. */
    var pending by mutableStateOf<Pair<Boolean, String>?>(null)

    fun wantsNewCel(page: InkPage, activeLayerId: String): Boolean =
        ActiveCanvasPreferences.value.animation.menu.pasteToCel == CelPasteMethod.NEW_LAYER &&
            AnimationCelNavigation.folderOf(page.layers, activeLayerId) != null
}

@Composable
internal fun AnimationCelPasteEffect(activeLayerId: String, canvas: InkCanvasView?, paste: (atViewCenter: Boolean) -> Unit) {
    val waiting = AnimationCelPaste.pending
    LaunchedEffect(activeLayerId, waiting) {
        val (atViewCenter, before) = waiting ?: return@LaunchedEffect
        if (activeLayerId == before) return@LaunchedEffect
        // The new cel's pixels load a moment after it is chosen.
        repeat(SURFACE_TRIES) {
            if (canvas?.rasterTileSurfaceFor(activeLayerId) != null) { AnimationCelPaste.pending = null; paste(atViewCenter); return@LaunchedEffect }
            delay(SURFACE_WAIT_MS)
        }
        AnimationCelPaste.pending = null
    }
}

private const val SURFACE_TRIES = 30
private const val SURFACE_WAIT_MS = 33L
