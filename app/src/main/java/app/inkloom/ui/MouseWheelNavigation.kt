package app.inkloom.ui

import kotlin.math.exp

/** What one mouse-wheel event does to the view when no wheel shortcut is set. */
internal sealed interface WheelStep {
    data class Zoom(val factor: Float) : WheelStep
    data class Pan(val dx: Float, val dy: Float) : WheelStep
}

/**
 * CSP's mouse wheel: the wheel scrolls the canvas, Shift turns that sideways, Ctrl zooms about
 * the pointer. One notch moves [pixelsPerNotch] or zooms by about 13 %.
 */
internal object MouseWheelNavigation {
    private const val ZOOM_PER_NOTCH = .12f

    fun step(vertical: Float, horizontal: Float, ctrl: Boolean, shift: Boolean, pixelsPerNotch: Float): WheelStep? {
        if (!vertical.isFinite() || !horizontal.isFinite() || vertical == 0f && horizontal == 0f) return null
        if (ctrl) return if (vertical == 0f) null else WheelStep.Zoom(exp(vertical * ZOOM_PER_NOTCH))
        // Wheel up scrolls up: the page moves down under the view.
        return if (shift) WheelStep.Pan((vertical - horizontal) * pixelsPerNotch, 0f)
        else WheelStep.Pan((0f - horizontal) * pixelsPerNotch, vertical * pixelsPerNotch)
    }
}
