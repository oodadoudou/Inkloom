package app.inkloom.ui

import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import app.inkloom.settings.ModifierKeyAssignment

/** The editor's modifier key and what Compose shows of it: its state and where the button sits on screen. */
@Stable
internal class ModifierKeyHost(val key: VirtualModifierKey) {
    var state by mutableStateOf(key.state)
        internal set
    /** The button's window bounds, so the canvas input proxy can keep its contacts. */
    var bounds by mutableStateOf<RectF?>(null)
}

/** One modifier key for the editor, handed to whichever canvas is active while [enabled]. */
@Composable
internal fun rememberModifierKeyHost(canvas: InkCanvasView?, enabled: Boolean, assignment: ModifierKeyAssignment): ModifierKeyHost {
    val host = remember { ModifierKeyHost(VirtualModifierKey()) }
    val currentCanvas by rememberUpdatedState(canvas)
    DisposableEffect(host) {
        // Space is released on the canvas that pressed it, even if the active page changed meanwhile.
        var spaceTarget: InkCanvasView? = null
        host.key.onChanged = { host.state = it }
        host.key.onSpace = { pressed ->
            if (pressed) {
                spaceTarget = currentCanvas
                spaceTarget?.pressVirtualSpace(true)
            } else {
                spaceTarget?.pressVirtualSpace(false)
                spaceTarget = null
            }
        }
        onDispose {
            host.key.reset()
            host.key.onChanged = {}
            host.key.onSpace = {}
        }
    }
    SideEffect { host.key.assignment = assignment }
    DisposableEffect(canvas, enabled) {
        canvas?.virtualModifierKey = host.key.takeIf { enabled }
        onDispose { if (canvas?.virtualModifierKey === host.key) canvas.virtualModifierKey = null }
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            host.key.reset()
            host.bounds = null
        }
    }
    return host
}
