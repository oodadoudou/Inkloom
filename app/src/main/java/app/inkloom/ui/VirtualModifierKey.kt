package app.inkloom.ui

import android.os.SystemClock
import app.inkloom.settings.ModifierKeyAssignment

/**
 * The editor's one on-canvas modifier key. The floating button drives it; the active canvas reads
 * [modifiers] beside the hardware keys and reports contacts so a tap latch lasts one contact.
 * Space is not a modifier, so its press and release go out through [onSpace] to the shortcut path.
 */
internal class VirtualModifierKey(private val clock: () -> Long = SystemClock::uptimeMillis) {
    var state: VirtualModifierState = VirtualModifierState()
        private set
    var assignment: ModifierKeyAssignment = ModifierKeyAssignment.SHIFT
        set(value) {
            if (field == value) return
            val spaceBefore = spaceDown
            field = value
            publishSpace(spaceBefore)
        }
    var onChanged: (VirtualModifierState) -> Unit = {}
    var onSpace: (Boolean) -> Unit = {}

    private val spaceDown get() = state.active && assignment.space

    /** The edge keyboard's keys, read with this one: the canvas sees every held key at once. */
    var companions: List<VirtualModifierKey> = emptyList()

    val modifiers: CanvasModifiers
        get() = companions.fold(if (state.active) CanvasModifiers.of(assignment) else CanvasModifiers.NONE) { all, key -> all + key.modifiers }

    fun press() = update(state.press())
    fun release(tap: Boolean) = update(state.release(clock(), tap))
    fun cancelHold() = update(state.cancelHold())
    fun contactStarted() { companions.forEach { it.contactStarted() }; update(state.contactStarted()) }
    fun contactEnded() { companions.forEach { it.contactEnded() }; update(state.contactEnded()) }
    fun reset() = update(VirtualModifierState())

    private fun update(next: VirtualModifierState) {
        if (next == state) return
        val spaceBefore = spaceDown
        state = next
        publishSpace(spaceBefore)
        onChanged(next)
    }

    private fun publishSpace(before: Boolean) {
        val after = spaceDown
        if (before != after) onSpace(after)
    }
}
