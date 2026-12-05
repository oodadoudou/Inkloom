package app.inkloom.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import app.inkloom.document.AnimationEdits
import app.inkloom.document.InkPage

/**
 * CSP's Check cel motion by key input, in the cels' layer order from the bottom: 1–9 or F1–F9 show
 * that cel; ↑ and → step up, ← and ↓ down. Holding ↑ or ← and letting go shows the cel picked in the
 * Layer palette again; → and ↓ keep the last one. Closing keeps the last cel shown when asked to, else
 * shows the cel that was picked.
 */
object CelMotionKeys {
    /** The cel a key shows among [cels] (bottom first) with [shown] showing, or null for other keys. */
    fun celFor(key: Key, cels: List<String>, shown: String?): String? {
        if (cels.isEmpty()) return null
        val index = cels.indexOf(shown)
        number(key)?.let { return cels.getOrNull(it - 1) }
        return when (key) {
            Key.DirectionUp, Key.DirectionRight -> cels[(index + 1).mod(cels.size)]
            Key.DirectionLeft, Key.DirectionDown -> cels[(if (index < 0) 0 else index - 1).mod(cels.size)]
            else -> null
        }
    }

    /**
     * CSP's Check previous and next cels with keys: 4 to 1 show the cels one to four below [picked]
     * among [cels] (bottom first), 6 to 9 the cels one to four above, 5 the picked cel itself.
     */
    fun surroundingCel(key: Key, cels: List<String>, picked: String?): String? {
        val n = number(key) ?: return null
        val index = cels.indexOf(picked).takeIf { it >= 0 } ?: return null
        return cels.getOrNull(index + n - 5)
    }

    /**
     * The cels of [folderId] the keys step through, bottom first; with [onlyVisible], not the hidden ones: a cel at no opacity,
     * or a cel folder whose layers are all hidden.
     */
    fun cels(page: InkPage, folderId: String, onlyVisible: Boolean): List<String> = page.layers.filter { it.parentId == folderId }
        .filter { cel -> !onlyVisible || (cel.opacity > 0f && page.layers.filter { it.parentId == cel.id }.let { inside -> inside.isEmpty() || inside.any { it.visible } }) }
        .map { it.id }

    /** Whether letting go of [key] goes back to the cel picked in the Layer palette. */
    fun returnsOnRelease(key: Key): Boolean = key == Key.DirectionUp || key == Key.DirectionLeft

    private val digits = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)
    private val functions = listOf(Key.F1, Key.F2, Key.F3, Key.F4, Key.F5, Key.F6, Key.F7, Key.F8, Key.F9)

    private fun number(key: Key): Int? = (digits.indexOf(key).takeIf { it >= 0 } ?: functions.indexOf(key).takeIf { it >= 0 })?.plus(1)
}

@Composable
internal fun CelMotionKeyCheckDialog(page: InkPage, folderId: String, picked: String?, play: AnimationPlayState, tr: (String, String) -> String,
                                     onEdit: TimelineEdit, surrounding: Boolean = false, onClose: () -> Unit) {
    val cels = CelMotionKeys.cels(page, folderId, play.keyOnlyVisible)
    val original = remember { picked?.takeIf { page.layers.any { l -> l.id == it && l.parentId == folderId } } ?: page.layers.firstOrNull { it.id == folderId }?.animation?.current }
    // The cels show on screen only while checking, so keys add no undo steps; the page changes once, when it ends.
    val shown = play.keyPreview?.second ?: original
    var keepLast by rememberSaveable { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { play.keyPreview = null } }
    fun show(cel: String?) { if (cel != null) play.keyPreview = folderId to cel }
    fun close() {
        val last = play.keyPreview?.second
        play.keyPreview = null
        if (keepLast && last != null && last != original) onEdit { AnimationEdits.show(it, folderId, last) }
        onClose()
    }
    val title = if (surrounding) tr("Check previous and next cels with keys", "通过按键确认前后赛璐") else tr("Check cel motion by key input", "通过按键确认赛璐动作")
    StudioDialog(onDismissRequest = ::close, title = { Text(title) }, text = {
        Column(Modifier.fillMaxWidth().focusRequester(focus).focusable().onPreviewKeyEvent { event ->
            when (event.type) {
                KeyEventType.KeyDown -> (if (surrounding) CelMotionKeys.surroundingCel(event.key, cels, original) else CelMotionKeys.celFor(event.key, cels, shown))
                    ?.let { show(it); true } ?: false
                KeyEventType.KeyUp -> if (!surrounding && CelMotionKeys.returnsOnRelease(event.key)) { show(original); true } else false
                else -> false
            }
        }) {
            StudioCheckRow(tr("Only check visible layers", "仅确认显示的图层"), play.keyOnlyVisible, { play.keyOnlyVisible = it })
            StudioCheckRow(tr("Prioritize display speed", "优先显示速度"), play.keyFast, { play.keyFast = it })
            StudioCheckRow(tr("When command is finished, go to the last shown layer", "结束时转到最后显示的图层"), keepLast, { keepLast = it })
            StudioButton(tr("Revert to original view", "恢复原来的显示"), { show(original) })
        }
    }, confirmButton = { TextButton(::close) { Text(tr("Close", "关闭")) } })
}
