package app.inkloom.settings

import android.view.MotionEvent

/** One side button of the pen: what it does, and whether it does it while held or switches on a tap. */
data class StylusButtonBinding(val action: StylusButtonAction = StylusButtonAction.NONE, val trigger: ShortcutTrigger = ShortcutTrigger.HOLD)

/** The pen's side buttons. The canvas and the colour boards read every stylus event's button state through this one map. */
data class StylusButtonMap(
    val primary: StylusButtonBinding = StylusButtonBinding(StylusButtonAction.ERASER),
    val secondary: StylusButtonBinding = StylusButtonBinding(StylusButtonAction.EYEDROPPER),
    val third: StylusButtonBinding = StylusButtonBinding(StylusButtonAction.ERASER),
) {
    /** The binding of one of [BUTTONS]. */
    fun binding(button: Int): StylusButtonBinding = when (button) {
        MotionEvent.BUTTON_STYLUS_PRIMARY -> primary
        MotionEvent.BUTTON_STYLUS_SECONDARY -> secondary
        MotionEvent.BUTTON_TERTIARY -> third
        else -> StylusButtonBinding()
    }

    /** What the buttons held in an event's [buttonState] ask for. */
    fun action(buttonState: Int): StylusButtonAction {
        val held = held(buttonState)
        return BUTTONS.firstOrNull { held and it != 0 }?.let { binding(it).action } ?: StylusButtonAction.NONE
    }

    companion object {
        val BUTTONS = listOf(MotionEvent.BUTTON_STYLUS_PRIMARY, MotionEvent.BUTTON_STYLUS_SECONDARY, MotionEvent.BUTTON_TERTIARY)

        /**
         * The side buttons held in [buttonState]. The third button of a three-button pen arrives as
         * BUTTON_TERTIARY or as both other buttons at once; either way it is that one button.
         */
        fun held(buttonState: Int): Int {
            val pair = MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY
            val third = buttonState and MotionEvent.BUTTON_TERTIARY != 0 || buttonState and pair == pair
            return if (third) MotionEvent.BUTTON_TERTIARY else buttonState and pair
        }
    }
}

val AppSettings.stylusButtons: StylusButtonMap
    get() = StylusButtonMap(
        StylusButtonBinding(stylusPrimaryButton, stylusPrimaryTrigger),
        StylusButtonBinding(stylusSecondaryButton, stylusSecondaryTrigger),
        StylusButtonBinding(stylusThirdButton, stylusThirdTrigger),
    )
