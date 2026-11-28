package app.inkloom.ui

import app.inkloom.document.ViewportGeometry
import app.inkloom.document.ViewportState
import app.inkloom.document.ViewportTransform
import app.inkloom.settings.CanvasPreferences

/** View > Zoom in / out and Rotate left / right, by Preferences > Canvas's Scale list and Angle step. */
internal object CanvasViewSteps {
    /** [state] zoomed to the next scale in the list, about the view's centre. */
    fun zoomed(state: ViewportState, raw: String, view: InkCanvasView?, zoomIn: Boolean, geometry: ViewportGeometry?): ViewportState {
        val preferences = CanvasPreferences.decode(raw)
        // At zoom 1 the page fills the view: this many screen pixels show one image pixel.
        val fit = view?.let { it.width / it.pageModelWidth.coerceAtLeast(1f) }?.takeIf { it.isFinite() && it > 0f } ?: 1f
        val current = state.scale * fit * 100f
        val factor = preferences.nextScale(current, zoomIn) / current
        return if (!factor.isFinite() || factor == 1f) state else ViewportTransform.zoomAround(state, factor, 0f, 0f, geometry = geometry)
    }

    /** Degrees to turn by: the Angle step, to the right or left. */
    fun rotation(raw: String, right: Boolean): Float = CanvasPreferences.decode(raw).angleStep * if (right) 1f else -1f
}
