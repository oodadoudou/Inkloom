package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageElement
import app.inkloom.engine.v5.history.HistoryStep

/** A move of one or several page objects as one undo step, as CSP moves a selection of objects. */
internal object ElementGroupMove {
    /** The objects of [page] that [moved] replaces, as they were. */
    fun originals(page: InkPage, moved: List<PageElement>): List<PageElement> {
        val byId = page.elements.associateBy { it.id }
        return moved.mapNotNull { byId[it.id] }
    }

    /** Writes [moved] (objects of [page]) with [write] and records one step that puts them back. */
    fun apply(page: InkPage, moved: List<PageElement>, view: InkCanvasView?, write: (PageElement) -> Unit) {
        val before = originals(page, moved).takeIf { it.isNotEmpty() && it != moved } ?: return
        moved.forEach(write)
        view?.recordExternalEdit(undo = { before.forEach(write) }, redo = { moved.forEach(write) }, step = HistoryStep.EDIT)
    }
}
