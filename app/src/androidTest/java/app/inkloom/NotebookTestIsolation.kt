package app.inkloom

import android.content.Context
import app.inkloom.document.FileDocumentStore
import app.inkloom.document.InkDocument
import app.inkloom.document.InkPage

/** Start each UI scenario with its own notebook checkpoints, recovery journal, folder index and materials library. */
internal fun resetNotebookTestLibrary(context: Context) {
    check(context.filesDir.resolve("documents").deleteRecursively())
    context.filesDir.resolve("journal.jsonl").let { check(!it.exists() || it.delete()) }
    context.filesDir.resolve("library.json").let { check(!it.exists() || it.delete()) }
    context.filesDir.resolve("materials.json").let { check(!it.exists() || it.delete()) }
    context.filesDir.resolve("reference-images").deleteRecursively()
    // The page navigator pill remembers where it was dragged; tests start with it in its own corner.
    context.getSharedPreferences("inkloom_page_navigator", Context.MODE_PRIVATE).edit().clear().commit()
    // Notebooks reopen at their last page; each scenario starts at the first.
    context.getSharedPreferences("inkloom_notebook_resume", Context.MODE_PRIVATE).edit().clear().commit()
    seedTestNotebooks(context)
}

/**
 * The app no longer adds sample notebooks to an empty Library. UI scenarios were written against
 * these two notebooks, so the test process provides them instead.
 */
internal fun seedTestNotebooks(context: Context) {
    val store = FileDocumentStore(context.filesDir)
    if (store.list().isNotEmpty()) return
    listOf(
        InkDocument(title = "Distributed Systems", coverArgb = 0xFF202020, pages = List(3) { InkPage(title = "Page ${it + 1}") }),
        InkDocument(title = "CS336 Reading Notes", coverArgb = 0xFF707070, pages = List(2) { InkPage(title = "Page ${it + 1}") }),
    ).forEach(store::save)
}

/**
 * Puts the Studio palette in the page's top-left corner, as a user who placed it there, with its
 * drawing pad hidden, so strokes along the bottom of the page land on the canvas beside it.
 */
fun placeStudioPalette(context: Context) {
    val store = app.inkloom.settings.EditorWorkspaceStore(context)
    val layout = store.load().layout
    store.updateLayout(layout.copy(
        floating = layout.floating.map { window ->
            if (app.inkloom.settings.EditorPanel.BRUSH_DETAIL in app.inkloom.settings.EditorPanelLayouts.members(window.node))
                window.copy(rect = app.inkloom.settings.PanelRect(64f, 8f, 460f, 420f)) else window
        },
        placed = layout.placed + app.inkloom.settings.EditorPanel.BRUSH_DETAIL,
    ))
    context.getSharedPreferences(app.inkloom.settings.BrushStudioPadStore.FILE, Context.MODE_PRIVATE).edit()
        .putBoolean("shown", false).commit()
}

/** Puts the tool options in the column beside the rail, as the Procreate layout does, for tests of that column. */
fun useSideColumn(context: android.content.Context) {
    app.inkloom.settings.EditorWorkspaceStore(context).updateToolRail(
        app.inkloom.settings.ToolRailLayout.capture(app.inkloom.settings.AppSettings(contextBar = false)))
}
