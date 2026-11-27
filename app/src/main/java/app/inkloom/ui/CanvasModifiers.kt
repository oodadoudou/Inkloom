package app.inkloom.ui

import android.view.KeyEvent
import app.inkloom.settings.ModifierKeyAssignment

/** The modifiers in force for a canvas contact: hardware keys, the event's meta state and the on-canvas key, merged. */
internal data class CanvasModifiers(
    val shift: Boolean = false,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val space: Boolean = false,
) {
    operator fun plus(other: CanvasModifiers) =
        CanvasModifiers(shift || other.shift, ctrl || other.ctrl, alt || other.alt, space || other.space)

    companion object {
        val NONE = CanvasModifiers()

        fun fromMeta(metaState: Int) = CanvasModifiers(
            shift = metaState and KeyEvent.META_SHIFT_ON != 0,
            ctrl = metaState and KeyEvent.META_CTRL_ON != 0,
            alt = metaState and KeyEvent.META_ALT_ON != 0,
        )

        fun of(assignment: ModifierKeyAssignment) =
            CanvasModifiers(assignment.shift, assignment.ctrl, assignment.alt, assignment.space)
    }
}

internal enum class ModifierLatch { OFF, ONCE, LOCKED }

/**
 * The on-canvas modifier key. Held, it is active until the finger lifts. A tap latches it for the
 * next canvas contact (it clears when that contact ends); a second tap within [DOUBLE_TAP_MILLIS]
 * locks it until it is tapped again, like CSP's Toggle mode. A hold that was used by a contact is
 * not a tap.
 */
internal data class VirtualModifierState(
    val latch: ModifierLatch = ModifierLatch.OFF,
    val held: Boolean = false,
    val usedWhileHeld: Boolean = false,
    val lastTapAt: Long? = null,
) {
    val active: Boolean get() = held || latch != ModifierLatch.OFF

    fun press() = copy(held = true, usedWhileHeld = false)

    /** The finger left as a drag or opened the menu: the hold ends without counting as a tap. */
    fun cancelHold() = copy(held = false, usedWhileHeld = false)

    fun release(now: Long, tap: Boolean): VirtualModifierState {
        if (!held) return this
        val released = cancelHold()
        return if (tap && !usedWhileHeld) released.tapped(now) else released
    }

    fun contactStarted() = if (held) copy(usedWhileHeld = true) else this

    fun contactEnded() = if (latch == ModifierLatch.ONCE) copy(latch = ModifierLatch.OFF, lastTapAt = null) else this

    private fun tapped(now: Long) = when (latch) {
        ModifierLatch.OFF -> copy(latch = ModifierLatch.ONCE, lastTapAt = now)
        ModifierLatch.ONCE ->
            if (lastTapAt != null && now - lastTapAt in 0..DOUBLE_TAP_MILLIS) copy(latch = ModifierLatch.LOCKED, lastTapAt = null)
            else copy(latch = ModifierLatch.OFF, lastTapAt = null)
        ModifierLatch.LOCKED -> copy(latch = ModifierLatch.OFF, lastTapAt = null)
    }

    companion object {
        const val DOUBLE_TAP_MILLIS = 300L
    }
}
