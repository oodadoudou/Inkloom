package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageElement
import app.inkloom.engine.v5.history.HistoryStep

/** A move of one or several page objects as one undo step. */
internal object ElementGroupMove {
    /** The objects of [page] that [moved] replaces, as they were. */
    fun originals(page: InkPage, moved: List<PageElement>): List<PageElement> {
        val byId = page.elements.associateBy { it.id }
        return moved.mapNotNull { byId[it.id] }
    }

    /** Writes [moved] (objects of [page]) with [write] and records one step that puts them back. */
    fun apply(page: InkPage, group: List<PageElement>, view: InkCanvasView?, write: (PageElement) -> Unit) {
        val moved = app.inkloom.document.BalloonLinks.withoutCarriedTexts(group)
        val before = originals(page, moved).takeIf { it.isNotEmpty() && it != moved } ?: return
        moved.forEach(write)
        view?.recordExternalEdit(undo = { before.forEach(write) }, redo = { moved.forEach(write) }, step = HistoryStep.EDIT)
    }
}

/**
 * Page object edits as undo steps, one each: an object added or changed, objects removed.
 * Changes to the same object in quick succession (a slider being dragged) are one step.
 */
internal object ElementHistory {
    private const val MERGE_MS = 700L

    private class Change(val id: String, val before: PageElement?, var after: PageElement, var at: Long)
    private var last: Change? = null

    /** The pictures and masks [elements] draw from, which must outlive them while a step can bring them back. */
    private fun assets(elements: List<PageElement>): List<String> = elements.mapNotNull {
        when (it) {
            is PageElement.Image -> it.assetPath
            is PageElement.Shape -> it.maskAssetPath
            is PageElement.Fill -> it.maskAssetPath
            else -> null
        }
    }

    /** Writes [element] (as stored on [page]) and records a step that puts back what was there, or removes it if new. */
    fun upsert(page: InkPage, element: PageElement, view: InkCanvasView?, write: (PageElement) -> Unit, remove: (String) -> Unit,
               retain: (List<String>) -> () -> Unit, now: Long = android.os.SystemClock.uptimeMillis()) {
        val before = page.elements.firstOrNull { it.id == element.id }
        if (before == element) return
        write(element)
        val previous = last
        if (previous != null && previous.id == element.id && previous.after == before && now - previous.at <= MERGE_MS) {
            previous.after = element; previous.at = now; return
        }
        val change = Change(element.id, before, element, now)
        last = change
        if (view == null) return
        val release = retain(assets(listOfNotNull(before, element)))
        view.recordExternalEdit(undo = { last = null; change.before?.let(write) ?: remove(change.id) },
            redo = { last = null; write(change.after) }, dispose = release, step = HistoryStep.EDIT)
    }

    /** Writes several objects at once (a balloon with its text), as one step. */
    fun upsertAll(page: InkPage, elements: List<PageElement>, view: InkCanvasView?, write: (PageElement) -> Unit, remove: (String) -> Unit) {
        val byId = page.elements.associateBy { it.id }
        val changed = elements.filter { byId[it.id] != it }
        if (changed.isEmpty()) return
        last = null
        changed.forEach(write)
        view?.recordExternalEdit(undo = { changed.asReversed().forEach { e -> byId[e.id]?.let(write) ?: remove(e.id) } },
            redo = { changed.forEach(write) }, step = HistoryStep.EDIT)
    }

    /** Removes the objects [ids] of [page] and records a step that brings them back; their pictures are kept while it can. */
    fun remove(page: InkPage, ids: Collection<String>, view: InkCanvasView?, write: (PageElement) -> Unit, remove: (String) -> Unit,
               retain: (List<String>) -> () -> Unit) {
        val removed = page.elements.filter { it.id in ids }
        if (removed.isEmpty()) return
        last = null
        val release = retain(assets(removed))
        removed.forEach { remove(it.id) }
        view?.recordExternalEdit(undo = { removed.forEach(write) }, redo = { removed.forEach { remove(it.id) } }, dispose = release, step = HistoryStep.EDIT)
            ?: release()
    }
}
