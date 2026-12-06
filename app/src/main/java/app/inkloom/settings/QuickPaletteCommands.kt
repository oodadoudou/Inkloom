package app.inkloom.settings

/** The radial quick palette's eight slots, each a command id or empty, clockwise from the top. */
object QuickPaletteCommands {
    const val COUNT = 8
    private const val MAX_ID_LENGTH = 128

    /** The slices before they could be edited. */
    val DEFAULT: List<String> = listOf(
        ShortcutAction.EYEDROPPER_TOOL.name,
        ShortcutAction.TOGGLE_BRUSH_PANEL.name,
        ShortcutAction.REDO.name,
        ShortcutAction.TOGGLE_LAYER_PANEL.name,
        CommandCatalog.SWAP_COLORS,
        CommandCatalog.COLOR_PANEL,
        ShortcutAction.UNDO.name,
        CommandCatalog.ERASER,
    )

    fun normalize(values: List<String>): List<String> = List(COUNT) { index ->
        values.getOrNull(index)?.trim()?.filterNot { it == '|' }?.take(MAX_ID_LENGTH).orEmpty()
    }

    fun withSlot(values: List<String>, index: Int, id: String?): List<String> =
        normalize(values).mapIndexed { slot, current -> if (slot == index) id.orEmpty() else current }

    fun encode(values: List<String>): String = normalize(values).joinToString("|")

    /** Settings saved before the palette was editable get [DEFAULT]. */
    fun decode(text: String?): List<String> = if (text == null) DEFAULT else normalize(text.split('|').map(app.inkloom.document.LegacyKeys::command))
}
