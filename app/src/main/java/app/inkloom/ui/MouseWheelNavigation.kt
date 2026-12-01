package app.inkloom.ui

import kotlin.math.exp

/** What one mouse-wheel event does to the view when no wheel shortcut is set. */
internal sealed interface WheelStep {
    data class Zoom(val factor: Float) : WheelStep
    data class Pan(val dx: Float, val dy: Float) : WheelStep
    data class Rotate(val degrees: Float) : WheelStep
}

/**
 * CSP's mouse wheel: the wheel scrolls the canvas, Shift turns that sideways, Ctrl zooms about
 * the pointer. One notch moves [pixelsPerNotch] or zooms by about 13 %.
 */
internal object MouseWheelNavigation {
    private const val ZOOM_PER_NOTCH = .12f

    private const val DEGREES_PER_NOTCH = 15f

    fun step(vertical: Float, horizontal: Float, ctrl: Boolean, shift: Boolean, pixelsPerNotch: Float): WheelStep? =
        step(vertical, horizontal, ModifierKeySettings().wheel(CanvasModifiers(shift = shift, ctrl = ctrl)), pixelsPerNotch)

    /** One wheel event doing [action] (Modifier Key Settings' wheel for the held keys). */
    fun step(vertical: Float, horizontal: Float, action: WheelAction, pixelsPerNotch: Float): WheelStep? {
        if (!vertical.isFinite() || !horizontal.isFinite() || vertical == 0f && horizontal == 0f) return null
        return when (action) {
            WheelAction.ZOOM -> if (vertical == 0f) null else WheelStep.Zoom(exp(vertical * ZOOM_PER_NOTCH))
            WheelAction.ROTATE -> if (vertical == 0f) null else WheelStep.Rotate(-vertical * DEGREES_PER_NOTCH)
            // Wheel up scrolls up: the page moves down under the view.
            WheelAction.SCROLL_SIDEWAYS -> WheelStep.Pan((vertical - horizontal) * pixelsPerNotch, 0f)
            WheelAction.SCROLL -> WheelStep.Pan((0f - horizontal) * pixelsPerNotch, vertical * pixelsPerNotch)
            WheelAction.NONE -> null
        }
    }
}
