package app.inkloom.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntRect

/** What opened the brush pop-up: the button's bounds in its window (px), which way to open, and the group to show. */
internal data class BrushPopupRequest(val anchor: IntRect, val side: BrushPopupSide, val group: String? = null)

/** The pop-up's size in dp and the list's share of it, as saved. */
internal data class BrushPopupSize(val widthDp: Float, val heightDp: Float, val split: Float)

/**
 * Whether the brush pop-up is open and from where. A second tap on its button closes it. The tap
 * that lands on the button while the pop-up is open first reaches the pop-up as a touch outside,
 * which dismisses it, so a request right after a dismiss is the same tap and does not reopen it.
 */
@Stable
internal class BrushPopupState(private val clock: () -> Long = { android.os.SystemClock.uptimeMillis() }) {
    var request: BrushPopupRequest? by mutableStateOf(null)
        private set
    /** Stacked panes: the settings show only their header. */
    var settingsCollapsed: Boolean by mutableStateOf(false)
    private var closedAt = Long.MIN_VALUE / 2

    val isOpen: Boolean get() = request != null

    fun toggle(next: BrushPopupRequest) {
        when {
            request != null -> close()
            clock() - closedAt < REOPEN_GUARD_MS -> Unit
            else -> request = next
        }
    }

    fun close() {
        request = null
    }

    /** Closed by a touch outside it, which may be the press of the button that would reopen it. */
    fun dismiss() {
        if (request == null) return
        request = null
        closedAt = clock()
    }

    private companion object {
        const val REOPEN_GUARD_MS = 350L
    }
}
