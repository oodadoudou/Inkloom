package app.inkloom.settings

import app.inkloom.document.VectorEraseMode

/** The vector eraser mode the settings choose. */
val AppSettings.vectorEraseMode: VectorEraseMode
    get() = when {
        vectorEraseUpToIntersection -> VectorEraseMode.UP_TO_INTERSECTION
        vectorEraseWholeLine -> VectorEraseMode.WHOLE_LINE
        else -> VectorEraseMode.TOUCHED_AREA
    }

/** These settings with the vector eraser set to [mode]. */
fun AppSettings.withVectorEraseMode(mode: VectorEraseMode): AppSettings = copy(
    vectorEraseWholeLine = mode == VectorEraseMode.WHOLE_LINE,
    vectorEraseUpToIntersection = mode == VectorEraseMode.UP_TO_INTERSECTION,
)
