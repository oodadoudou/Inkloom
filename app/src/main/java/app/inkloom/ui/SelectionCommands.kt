package app.inkloom.ui

import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog

/** The editor's settings and canvas, as the selection commands of the Select, Edit and View menus use them. */
internal class SelectionCommandHandlers(
    val settings: () -> AppSettings,
    val change: (AppSettings) -> Unit,
    val canvas: () -> InkCanvasView?,
    /** Switches to the Object tool, which shows picked vector lines. */
    val objectTool: () -> Unit,
    /** Tells the user why a command did nothing, in English and Chinese. */
    val say: (String, String) -> Unit,
    /** Convert to selection layer, and Convert selection layer to selection. */
    val toSelectionLayer: () -> Unit = {},
    val fromSelectionLayer: () -> Unit = {},
    /** Copies the selection's pixels, whatever object or line is picked. */
    val copySelectedPixels: () -> Unit = {},
    val pasteKeepingSelection: () -> Unit = {},
)

/** One command per entry of [CommandCatalog.selectionCommands]; the View switches light while on. */
internal fun selectionCommands(handlers: SelectionCommandHandlers?): List<EditorCommand> = CommandCatalog.selectionCommands.map { spec ->
    EditorCommand(spec.id, enabled = { handlers != null }, selected = { handlers?.let { viewSnapOn(spec.id, it.settings()) } == true }) {
        val h = handlers ?: return@EditorCommand
        when (spec.id) {
            CommandCatalog.SHRINK_SELECTION -> openSelectionDialog(h) { SelectionDialogState.modify = SelectionModify.SHRINK }
            CommandCatalog.EXPAND_SELECTION_1 -> openSelectionDialog(h) { h.canvas()?.expandSelection(1f) }
            CommandCatalog.SHRINK_SELECTION_1 -> openSelectionDialog(h) { h.canvas()?.shrinkSelection(1f) }
            CommandCatalog.COPY_SELECTED_PIXELS -> h.copySelectedPixels()
            CommandCatalog.PASTE_KEEPING_SELECTION -> h.pasteKeepingSelection()
            CommandCatalog.ADVANCED_FILL -> openSelectionDialog(h) { SelectionDialogState.advancedFill = true }
            CommandCatalog.SELECT_OVERLAPPING_VECTORS -> pickVectors(h, containedOnly = false)
            CommandCatalog.SELECT_VECTORS_IN_AREA -> pickVectors(h, containedOnly = true)
            CommandCatalog.TO_SELECTION_LAYER -> if (h.canvas()?.hasActiveSelection() == true) h.toSelectionLayer() else h.say("Make a selection first.", "请先创建选择范围。")
            CommandCatalog.SELECTION_LAYER_TO_SELECTION -> h.fromSelectionLayer()
            else -> toggledViewSnap(spec.id, h.settings())?.let(h.change)
        }
    }
}

/** Runs [open] when there is a selection to work on. */
internal fun openSelectionDialog(h: SelectionCommandHandlers, open: () -> Unit) {
    if (h.canvas()?.hasActiveSelection() == true) open() else h.say("Make a selection first.", "请先创建选择范围。")
}

private fun pickVectors(h: SelectionCommandHandlers, containedOnly: Boolean) {
    val view = h.canvas() ?: return
    if (!view.hasActiveSelection()) return h.say("Make a selection first.", "请先创建选择范围。")
    when (view.pickVectorsInSelection(containedOnly)) {
        null -> h.say("Choose a vector layer.", "请选择矢量图层。")
        0 -> h.say("No vector lines are in the selection.", "选择范围内没有矢量线。")
        else -> h.objectTool()
    }
}
