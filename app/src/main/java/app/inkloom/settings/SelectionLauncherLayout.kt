package app.inkloom.settings

/**
 * The buttons of CSP's Selection Launcher, in the user's order: the launcher's own selection
 * actions, and any command of [CommandCatalog] added from the command list.
 */
object SelectionLauncherLayout {
    const val DESELECT = "launcher.deselect"
    const val INVERT = "launcher.invert"
    const val EXPAND = "launcher.expand"
    const val FEATHER = "launcher.feather"
    const val FILL = "launcher.fill"
    const val DELETE = "launcher.delete"
    const val COPY = "launcher.copy"
    const val CUT = "launcher.cut"
    const val TRANSFORM = "launcher.transform"
    /** CSP's Crop: the canvas fitted to the selection. */
    const val CROP = "launcher.crop"
    /** CSP's New tone: a tone layer masked to the selection. */
    const val NEW_TONE = "launcher.newTone"

    /** Stored for a launcher the user emptied, which is not the same as one never changed. */
    private const val EMPTY = "-"

    val launcherItems: List<String> = listOf(DESELECT, INVERT, EXPAND, FEATHER, FILL, DELETE, COPY, CUT, TRANSFORM, CROP, NEW_TONE)

    val defaultItems: List<String> = launcherItems

    fun isLauncherItem(id: String): Boolean = id in launcherItems

    /** The saved order; nothing saved gives [defaultItems]. Ids [known] does not recognise are dropped. */
    fun decode(raw: String?, known: (String) -> Boolean = { CommandCatalog.find(it) != null }): List<String> {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return defaultItems
        if (text == EMPTY) return emptyList()
        return text.split(',').map { app.inkloom.document.LegacyKeys.command(it.trim()) }.filter { it.isNotEmpty() && (isLauncherItem(it) || known(it)) }.distinct()
    }

    fun encode(items: List<String>): String = items.distinct().joinToString(",").ifEmpty { EMPTY }

    /** [items] with [id] at the end, once. */
    fun add(items: List<String>, id: String): List<String> = if (id in items) items else items + id

    fun remove(items: List<String>, id: String): List<String> = items - id

    /** [items] with the one at [from] moved to index [to] of the result. */
    fun move(items: List<String>, from: Int, to: Int): List<String> {
        if (from !in items.indices) return items
        val moved = items.toMutableList()
        val item = moved.removeAt(from)
        moved.add(to.coerceIn(0, moved.size), item)
        return moved
    }
}
