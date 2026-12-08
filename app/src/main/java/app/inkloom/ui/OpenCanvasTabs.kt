package app.inkloom.ui

/**
 * One open canvas in the tab row under the canvas: its document, the zoom it was last shown at
 * (as a share of the page's own pixels, null until measured) and whether leaving it cleared undo
 * steps it had, so the tab can say so instead of dropping them silently.
 */
data class CanvasTab(val documentId: String, val zoomPercent: Float? = null, val undoCleared: Boolean = false)

/**
 * The canvases open in the editor, in the order they were opened. Only the current one holds a
 * live canvas: leaving a canvas saves it, releases its display caches and its undo history, and a
 * tab whose history held steps is marked until something new is drawn on it.
 */
data class OpenCanvasTabs(val tabs: List<CanvasTab> = emptyList()) {
    operator fun contains(documentId: String) = tabs.any { it.documentId == documentId }

    fun tab(documentId: String) = tabs.firstOrNull { it.documentId == documentId }

    /** [documentId] is now on screen: added at the end if it was not open yet. */
    fun opened(documentId: String) = if (documentId in this) this else copy(tabs = tabs + CanvasTab(documentId))

    /** The canvas was left with [undoSteps] steps in its history, which are now gone. */
    fun left(documentId: String, undoSteps: Int, zoomPercent: Float?) = update(documentId) {
        it.copy(undoCleared = it.undoCleared || undoSteps > 0,
            zoomPercent = zoomPercent?.takeIf { value -> value.isFinite() && value > 0f } ?: it.zoomPercent)
    }

    /** Something new was drawn: the history the tab shows belongs to this visit again. */
    fun edited(documentId: String) = update(documentId) { it.copy(undoCleared = false) }

    /** Closes [documentId]; returns the remaining tabs and the canvas to show next, if it was the current one. */
    fun closed(documentId: String): Pair<OpenCanvasTabs, String?> {
        val index = tabs.indexOfFirst { it.documentId == documentId }
        if (index < 0) return this to null
        val rest = tabs.filterIndexed { i, _ -> i != index }
        return OpenCanvasTabs(rest) to (rest.getOrNull(index) ?: rest.getOrNull(index - 1))?.documentId
    }

    /** Drops tabs whose documents were deleted or moved to the trash. */
    fun retained(existing: Set<String>) = tabs.filter { it.documentId in existing }.let { if (it.size == tabs.size) this else OpenCanvasTabs(it) }

    private fun update(documentId: String, change: (CanvasTab) -> CanvasTab) =
        if (documentId !in this) this else copy(tabs = tabs.map { if (it.documentId == documentId) change(it) else it })
}

/** What the current canvas last showed, kept so its tab can be updated once the canvas is gone. */
internal class CanvasTabRecord {
    var undoSteps = 0
    var zoomPercent: Float? = null
}
