package app.inkloom.settings

/** CSP's Brush Size palette: its sizes (px), the user's to add to or delete from. */
object BrushSizeList {
    /** CSP's own list, up to Inkloom's largest brush. */
    val STANDARD: List<Float> = listOf(.7f, 1f, 1.5f, 2f, 2.5f, 3f, 4f, 5f, 6f, 7f, 8f, 10f, 12f, 15f, 17f, 20f, 25f, 30f, 40f, 50f,
        60f, 70f, 80f, 100f, 120f, 150f, 170f, 200f, 250f, 300f, 400f)
    const val MAX = 60

    /**
     * The sizes [pixel] pages can use, rounded as the size bar shows them, sorted and distinct. A pixel
     * page shows only the whole sizes it can draw (1 to 32), so each tile is one size of the list and
     * deleting it takes it away.
     */
    fun shown(values: List<Float>, pixel: Boolean): List<Float> =
        values.filter { it.isFinite() && it > 0f && (!pixel || (it in 1f..PIXEL_MAX && it % 1f == 0f)) }.map { BrushSizePresets.rounded(it, pixel) }.distinct().sorted()

    private const val PIXEL_MAX = 32f

    fun added(values: List<Float>, size: Float): List<Float> =
        if (!size.isFinite() || size <= 0f || values.size >= MAX || values.any { BrushSizePresets.matches(size, it, false) }) values
        else (values + BrushSizePresets.rounded(size, false)).sorted()

    fun removed(values: List<Float>, size: Float): List<Float> = values.filterNot { BrushSizePresets.matches(it, size, false) }

    /** CSP's [ and ] (Previous / Next brush size): the next smaller or larger size of the palette; null at either end. */
    fun step(values: List<Float>, size: Float, up: Boolean, pixel: Boolean): Float? {
        val list = shown(values, pixel)
        val now = BrushSizePresets.rounded(size, pixel)
        return if (up) list.firstOrNull { it > now } else list.lastOrNull { it < now }
    }
}

/** CSP's Command Bar: the commands it shows, in order. */
object CommandBarItems {
    /** CSP's default bar, as far as Inkloom has the commands: save, undo, redo, clear, clear outside, fill, transform, deselect, the three snaps. */
    val DEFAULT: List<String> = listOf(
        ShortcutAction.SAVE_CHECKPOINT.name, ShortcutAction.UNDO.name, ShortcutAction.REDO.name,
        CommandCatalog.CLEAR_LAYER, CommandCatalog.CLEAR_OUTSIDE, CommandCatalog.FILL_SELECTION, CommandCatalog.TRANSFORM, ShortcutAction.DESELECT.name,
        CommandCatalog.SNAP_TO_RULER, CommandCatalog.SNAP_TO_SPECIAL_RULER, CommandCatalog.SNAP_TO_GRID,
    )
}
