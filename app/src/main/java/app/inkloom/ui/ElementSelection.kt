package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.document.InkPage
import app.inkloom.document.ObjectPick
import app.inkloom.document.PageElement
import app.inkloom.settings.ObjectSelectionMode

/**
 * The page objects the Object tool has selected. The app's selected element is the one whose settings
 * show (the last touched); [others] are the rest, which move, align and delete with it.
 */
internal class ElementSelection {
    var others by mutableStateOf<Set<String>>(emptySet())
        private set
    /** The primary this selection last set; any other change of the primary starts a single selection. */
    private var lastPrimary: String? = null
    private var pressChanged = false

    fun all(primary: String?): Set<String> = others + setOfNotNull(primary)

    /** The Text tool's own Selection mode while the Text tool selects; null leaves the Object tool's. */
    var textToolMode: ObjectSelectionMode? = null

    private fun mode() = textToolMode ?: ActiveCanvasPreferences.value.objectTool.selectionMode

    /** A contact on [id] begins; returns the primary to show. */
    fun press(primary: String?, id: String): String? {
        val before = all(primary)
        val next = ObjectPick.pressed(before, id, mode())
        pressChanged = next != before
        return set(next, id)
    }

    /** A contact on [id] ended without moving. */
    fun tap(primary: String?, id: String): String? =
        if (pressChanged) primary else set(ObjectPick.tapped(all(primary), id, mode()), id)

    /** The Text tool's Select text drag over the texts [hit], as its Selection mode says. */
    fun texts(primary: String?, hit: Set<String>): String? =
        set(mode().applied(all(primary), hit), primary?.takeIf { it in hit } ?: hit.lastOrNull())

    /** Select area by dragging over page objects ([hit]); [adding] is the add-to-pick modifier. */
    fun area(primary: String?, hit: Set<String>, adding: Boolean): String? =
        set(mode().applied(all(primary), hit, adding), primary?.takeIf { it in hit } ?: hit.lastOrNull())

    /** The selected objects of [page] after one of them, [id], was dragged, each [move]d; only [id] when it is not selected. */
    fun moved(page: InkPage, primary: String?, id: String, move: (PageElement) -> PageElement): List<PageElement> {
        val ids = all(primary).takeIf { id in it } ?: setOf(id)
        return page.elements.filter { it.id in ids }.map(move)
    }

    fun sync(primary: String?) {
        if (primary != lastPrimary) { others = emptySet(); lastPrimary = primary }
    }

    private fun set(next: Set<String>, preferred: String?): String? {
        val primary = preferred?.takeIf { it in next } ?: next.lastOrNull()
        others = next - setOfNotNull(primary)
        lastPrimary = primary
        return primary
    }
}

/** Keeps [selection] a single selection whenever something else changes the primary (a new text, Deselect). */
@Composable
internal fun ElementSelectionSync(selection: ElementSelection, primary: String?) {
    LaunchedEffect(primary) { selection.sync(primary) }
}

/** Ends an Object tool area drag over page objects on [page] in the page-fraction rectangle; returns the primary to show. */
internal fun ElementSelection.areaOver(page: InkPage, takes: (PageElement) -> Boolean, primary: String?, rect: FloatArray?, adding: Boolean): String? =
    area(primary, rect?.let { ObjectPick.inRectangle(page.elements.filter(takes), page.width, page.height, it[0], it[1], it[2], it[3]) } ?: emptySet(), adding)

/** The page objects an area drag can select on [page]: on shown, unlocked layers and selectable under the Object tool's rules. */
internal fun objectAreaTakes(page: InkPage, settings: app.inkloom.settings.AppSettings): (PageElement) -> Boolean {
    val open = page.layers.filter {
        app.inkloom.document.LayerHierarchy.effectiveVisible(page.layers, it) && !app.inkloom.document.LayerHierarchy.effectiveLocked(page.layers, it) &&
            it.role != app.inkloom.document.LayerRole.FOLDER
    }.mapTo(hashSetOf()) { it.id }
    return { it.layerId in open && ObjectLayerRules.takes(it, settings) }
}
