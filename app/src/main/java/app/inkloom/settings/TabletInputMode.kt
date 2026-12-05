package app.inkloom.settings

import kotlinx.serialization.Serializable

/**
 * CSP's Tablet and gesture / Tablet only / Gesture only commands: which inputs operate the canvas.
 * Tablet is the pen, gesture is the finger.
 */
@Serializable
enum class TabletInputMode {
    TABLET_AND_GESTURE, TABLET_ONLY, GESTURE_ONLY;

    /** Whether a contact is left off the canvas; [pen] is true for a pen or mouse, false for fingers alone. */
    fun ignores(pen: Boolean): Boolean = when (this) {
        TABLET_AND_GESTURE -> false
        TABLET_ONLY -> !pen
        GESTURE_ONLY -> pen
    }
}
