package app.inkloom.settings

import kotlinx.serialization.Serializable

/**
 * CSP's Zoom and Rotate tool settings, with its defaults: the Zoom in or Zoom out sub tool (ZoomExpand),
 * a drag that zooms left and right or (Zoom in on dragged area) fits the dragged box (ZoomDragType);
 * Rotate's Snap angle and its step (RotateLockAngle 0, RotateLockAngleStep 45) and Reset with
 * double-click (RotateDoubleClick 1).
 */
@Serializable
data class ViewToolExtras(
    val zoomOut: Boolean = false,
    val zoomDragArea: Boolean = false,
    val rotateSnap: Boolean = false,
    val rotateStep: Int = 45,
    val rotateDoubleTapReset: Boolean = true,
) {
    companion object {
        /** CSP's list of Snap angle steps. */
        val ROTATE_STEPS = listOf(1, 5, 10, 15, 30, 45, 90)
    }
}
