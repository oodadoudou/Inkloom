package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushPresetV5

/**
 * The Studio palette's settings while a gesture runs. Rows change [current] as a finger moves; a
 * finished gesture saves it to the brush once, so there is no Save or Cancel and every save is one
 * step of version history. Pure, so it is tested on the JVM.
 */
internal data class BrushStudioDraft(val saved: BrushPresetV5, val current: BrushPresetV5 = saved) {
    val changed: Boolean get() = current != saved

    fun change(next: BrushPresetV5): BrushStudioDraft = copy(current = next)

    /** What a finished gesture saves, or null when it changed nothing. */
    fun pending(): BrushPresetV5? = current.takeIf { changed }

    /** After a save: what was saved is the new baseline. */
    fun savedNow(): BrushStudioDraft = copy(saved = current)

    /** A save that failed: back to what the brush holds. */
    fun reverted(): BrushStudioDraft = BrushStudioDraft(saved)
}

/** Where the Studio palette puts its categories and drawing pad, by the panel's size in dp. */
internal data class BrushStudioBodyLayout(
    val categories: Categories,
    val categoryWidth: Float,
    val pad: Pad,
    val padHeight: Float,
) {
    /** A list beside the rows, or a boxed menu above them when the panel is narrow (as on a phone). */
    enum class Categories { LIST, MENU }
    enum class Pad { NONE, SIDE, BELOW }

    companion object {
        /** Narrower than this, the category list would squeeze the rows, so it becomes a menu. */
        const val LIST_MIN_WIDTH = 440f
        /** From this width the pad sits beside the rows instead of under them. */
        const val SIDE_PAD_MIN_WIDTH = 720f
        private const val PAD_MIN_HEIGHT = 120f
        private const val PAD_MAX_HEIGHT = 220f

        fun of(width: Float, height: Float, padShown: Boolean): BrushStudioBodyLayout {
            val categories = if (width >= LIST_MIN_WIDTH) Categories.LIST else Categories.MENU
            val categoryWidth = when {
                categories == Categories.MENU -> 0f
                width < 480f -> 104f
                width < SIDE_PAD_MIN_WIDTH -> 124f
                else -> 148f
            }
            val pad = when {
                !padShown -> Pad.NONE
                width >= SIDE_PAD_MIN_WIDTH -> Pad.SIDE
                else -> Pad.BELOW
            }
            val padHeight = if (pad == Pad.BELOW) (height * .4f).coerceIn(PAD_MIN_HEIGHT, PAD_MAX_HEIGHT) else 0f
            return BrushStudioBodyLayout(categories, categoryWidth, pad, padHeight)
        }
    }
}
