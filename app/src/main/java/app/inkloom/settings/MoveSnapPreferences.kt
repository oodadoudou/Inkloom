package app.inkloom.settings

import kotlinx.serialization.Serializable

/** What a layer being moved, and a picture being transformed, snap to. View > Snap can still turn each kind off. */
@Serializable
data class MoveSnapPreferences(
    /** The canvas's edges and centre lines (and a comic page's borders). */
    val canvas: Boolean = true,
    /** The edges and centres of what the other layers hold. */
    val layers: Boolean = false,
    /** How near, in screen pixels. */
    val distance: Float = 12f,
) {
    val on: Boolean get() = canvas || layers
    fun sanitized() = copy(distance = distance.takeIf(Float::isFinite)?.coerceIn(DISTANCES) ?: 12f)

    companion object {
        val DISTANCES = 1f..50f
        val OFF = MoveSnapPreferences(canvas = false, layers = false)
    }
}
