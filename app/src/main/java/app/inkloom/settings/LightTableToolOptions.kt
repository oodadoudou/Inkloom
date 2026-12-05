package app.inkloom.settings

import kotlinx.serialization.Serializable

/** The Light table tool's Drag operation: move the light table layer, or turn it. */
@Serializable
enum class LightTableDrag { MOVE, ROTATE }

/**
 * CSP's Light table tool settings, with its defaults (LightTableDragOperation 0, LightTableClickOperation 1,
 * LightTableTouchOperation 0): a drag moves, a tap sets the centre it turns and flips about, and two
 * fingers move, scale and turn it only when switched on.
 */
@Serializable
data class LightTableToolOptions(
    val drag: LightTableDrag = LightTableDrag.MOVE,
    val tapMovesCenter: Boolean = true,
    val twoFingerMove: Boolean = false,
    val twoFingerScale: Boolean = false,
    val twoFingerRotate: Boolean = false,
) {
    val twoFingers: Boolean get() = twoFingerMove || twoFingerScale || twoFingerRotate
}
