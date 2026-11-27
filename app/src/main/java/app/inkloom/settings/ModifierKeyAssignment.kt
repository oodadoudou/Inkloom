package app.inkloom.settings

/** What the on-canvas modifier key presses, as CSP's tablet modifier key: one of its keyboard modifiers or Space. */
enum class ModifierKeyAssignment(val shift: Boolean = false, val ctrl: Boolean = false, val alt: Boolean = false, val space: Boolean = false) {
    SHIFT(shift = true),
    CTRL(ctrl = true),
    ALT(alt = true),
    CTRL_ALT(ctrl = true, alt = true),
    SPACE(space = true),
    CTRL_SHIFT(shift = true, ctrl = true),
    SHIFT_ALT(shift = true, alt = true),
}

/** Where the modifier key sits, as fractions of the free canvas area; values outside 0..1 are pulled back in. */
object ModifierKeyPlacement {
    const val DEFAULT_X = 0f
    const val DEFAULT_Y = .62f

    fun clamp(value: Float, fallback: Float): Float = if (value.isFinite()) value.coerceIn(0f, 1f) else fallback
}
