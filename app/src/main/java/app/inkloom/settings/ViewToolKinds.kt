package app.inkloom.settings

/**
 * Clip Studio Paint's Zoom, Move (Hand, Rotate) and Move layer tools, each a rail button of its own.
 * They are UI-layer tools: picking one keeps the drawing tool ([app.inkloom.model.EditorTool]) and
 * turns canvas contacts into view navigation or a layer move until another tool is picked.
 */
enum class ViewToolKind { ZOOM, HAND, ROTATE, MOVE_LAYER }

object ViewToolKinds {
    /** CSP's Tool palette order, at its top. */
    val railKinds: List<ViewToolKind> = listOf(ViewToolKind.ZOOM, ViewToolKind.HAND, ViewToolKind.ROTATE, ViewToolKind.MOVE_LAYER)

    /** CSP's default tool keys (Tool Shortcuts): / Zoom, H Hand, R Rotate, K Move layer. Android key codes. */
    val keys: Map<Int, ViewToolKind> = mapOf(
        android.view.KeyEvent.KEYCODE_SLASH to ViewToolKind.ZOOM,
        android.view.KeyEvent.KEYCODE_H to ViewToolKind.HAND,
        android.view.KeyEvent.KEYCODE_R to ViewToolKind.ROTATE,
        android.view.KeyEvent.KEYCODE_K to ViewToolKind.MOVE_LAYER,
    )

    /** Arrow keys with Move layer: one pixel per press, ten with Shift, as CSP. Null for any other key. */
    fun nudge(keyCode: Int, shift: Boolean): Pair<Int, Int>? {
        val step = if (shift) 10 else 1
        return when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -step to 0
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> step to 0
            android.view.KeyEvent.KEYCODE_DPAD_UP -> 0 to -step
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 0 to step
            else -> null
        }
    }
}
