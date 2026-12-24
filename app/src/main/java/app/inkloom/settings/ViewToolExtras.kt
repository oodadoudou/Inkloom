package app.inkloom.settings

import kotlinx.serialization.Serializable

/**
 * Zoom and Rotate tool settings, with its defaults: the Zoom in or Zoom out sub tool (ZoomExpand),
 * a drag that zooms left and right or (Zoom in on dragged area) fits the dragged box (ZoomDragType);
 * Rotate's Snap angle and its step (RotateLockAngle 0, RotateLockAngleStep 45), Reset with
 * double-click (RotateDoubleClick 1), and the short stops two fingers find at even angles.
 */
@Serializable
data class ViewToolExtras(
    val zoomOut: Boolean = false,
    val zoomDragArea: Boolean = false,
    val rotateSnap: Boolean = false,
    val rotateStep: Float = 45f,
    val rotateDoubleTapReset: Boolean = true,
    val rotateStops: Boolean = true,
) {
    companion object {
        /** The list of Snap angle steps. */
        val ROTATE_STEPS = listOf(1f, 5f, 10f, 15f, 22.5f, 30f, 45f, 90f)
        /** Two fingers stop at each of these while Snap angle is off. */
        const val STOP_STEP = 22.5f
    }
}
