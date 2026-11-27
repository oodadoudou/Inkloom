package app.inkloom.brushpresetv5

import kotlinx.serialization.Serializable

/** Clip Studio Paint's Erase category. */
@Serializable
data class EraseSettings(
    /** Erase on all layers: one stroke erases every visible, unlocked layer under it. */
    val allLayers: Boolean = false,
    /** The vector eraser mode on vector layers; null keeps the app-wide mode. */
    val vector: VectorEraseKind? = null,
)

@Serializable
enum class VectorEraseKind { TOUCHED_AREA, UP_TO_INTERSECTION, WHOLE_LINE }
