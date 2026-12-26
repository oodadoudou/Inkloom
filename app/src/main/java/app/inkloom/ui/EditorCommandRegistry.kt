package app.inkloom.ui

import app.inkloom.document.CanvasFlip
import app.inkloom.model.EditorTool
import app.inkloom.settings.AutoAction
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.RasterFilterPreset
import app.inkloom.settings.ShortcutAction

/**
 * Runs the commands in [CommandCatalog.targetCommands] on the code the palettes' buttons use; the
 * editor's own is [EditorCommandWiring].
 */
internal interface EditorCommandTarget {
    fun run(id: String, editor: EditorCommandHandlers)
    fun enabled(id: String, editor: EditorCommandHandlers): Boolean = true
    fun selected(id: String, editor: EditorCommandHandlers): Boolean = false
}

/** The editor's own handlers, passed in so the registry reuses them rather than copying their logic. */
internal class EditorCommandHandlers(
    val shortcut: (ShortcutAction) -> Unit,
    val chooseTool: (EditorTool) -> Unit,
    val tool: () -> EditorTool,
    val panelActive: (EditorPanel) -> Boolean,
    val pixelArt: () -> Boolean,
    val canFlipCanvas: () -> Boolean,
    val swapColors: () -> Unit,
    val colorPanel: () -> Unit,
    val newFolder: () -> Unit,
    val clearLayer: () -> Unit,
    val layerComps: () -> Unit,
    val invertSelection: () -> Unit,
    val fillSelection: () -> Unit,
    val transform: () -> Unit,
    val flipCanvas: (CanvasFlip) -> Unit,
    val canvasOrientation: () -> Unit,
    val canvasSize: () -> Unit,
    val canvasFrame: () -> Unit,
    val filter: (Int) -> Unit,
    val exportPdf: () -> Unit,
    val exportPage: () -> Unit,
    val exportPages: (() -> Unit)?,
    val exportBundle: () -> Unit,
    val autoActions: () -> Unit,
    val playAutoAction: (String) -> Unit,
    val flipViewVertical: () -> Unit = {},
    val viewFlippedVertically: () -> Boolean = { false },
    val deleteEmptyLayers: () -> Unit = {},
    val deleteHiddenLayers: () -> Unit = {},
    val hideDraftLayers: () -> Unit = {},
    /** Null leaves the layer, selection and colour commands registered but unavailable. */
    val target: EditorCommandTarget? = null,
    /** Null leaves the View menu snap, grid and ruler bar commands registered but unavailable. */
    val viewSnap: ViewSnapHandlers? = null,
    /** Null leaves the Select, Edit and View menu selection commands registered but unavailable. */
    val selection: SelectionCommandHandlers? = null,
    /** Opens Save as (false) or Save duplicate (true); null leaves those commands unavailable. */
    val fileSave: ((Boolean) -> Unit)? = null,
    /** The commands with no menu item; null leaves them registered but unavailable. */
    val extra: EditorCommandTarget? = null,
    /** Edit > Align/Distribute; null leaves those commands registered but unavailable. */
    val align: AlignCommandHandlers? = null,
    /** Image > Infinite canvas: whether the page is infinite, and turning it on or off. */
    val infiniteCanvas: () -> Boolean = { false },
    val toggleInfiniteCanvas: () -> Unit = {},
)

/** Builds the registry for every command in [CommandCatalog], reporting runs to [onRun]. */
internal fun editorCommandRegistry(handlers: EditorCommandHandlers, autoActions: List<AutoAction>, onRun: (String) -> Unit): CommandRegistry =
    CommandRegistry(shortcutCommands(handlers) + menuCommands(handlers) + filterCommands(handlers) + targetCommands(handlers) + viewSnapCommands(handlers.viewSnap) + selectionCommands(handlers.selection) + fileCommands(handlers.fileSave) + filesPrintCommands(handlers.fileSave != null) + mediaCommands(handlers.fileSave != null) + extraCommands(handlers) + alignCommands(handlers.align) + autoActions.map { action ->
        EditorCommand(CommandCatalog.autoActionCommandId(action.id)) { handlers.playAutoAction(action.id) }
    }, onRun)

private fun shortcutCommands(h: EditorCommandHandlers): List<EditorCommand> = CommandCatalog.shortcutCommands.mapNotNull { spec ->
    val action = spec.action ?: return@mapNotNull null
    val selected: () -> Boolean = when (action) {
        ShortcutAction.EYEDROPPER_TOOL -> { { h.tool() == EditorTool.EYEDROPPER } }
        ShortcutAction.TOGGLE_BRUSH_PANEL -> { { h.panelActive(EditorPanel.BRUSHES) } }
        ShortcutAction.TOGGLE_LAYER_PANEL -> { { h.panelActive(EditorPanel.LAYERS) } }
        else -> { { false } }
    }
    EditorCommand(spec.id, selected = selected) { h.shortcut(action) }
}

private fun menuCommands(h: EditorCommandHandlers): List<EditorCommand> = listOf(
    EditorCommand(CommandCatalog.ERASER, swapped = { h.tool() == EditorTool.ERASER }) {
        h.chooseTool(if (h.tool() == EditorTool.ERASER) EditorTool.PEN else EditorTool.ERASER)
    },
    EditorCommand(CommandCatalog.FILL_TOOL, selected = { h.tool() == EditorTool.FILL }) { h.chooseTool(EditorTool.FILL) },
    EditorCommand(CommandCatalog.INVERT_SELECTION, run = h.invertSelection),
    EditorCommand(CommandCatalog.FILL_SELECTION, run = h.fillSelection),
    EditorCommand(CommandCatalog.TRANSFORM, run = h.transform),
    EditorCommand(CommandCatalog.SWAP_COLORS, run = h.swapColors),
    EditorCommand(CommandCatalog.FLIP_CANVAS_HORIZONTAL, enabled = h.canFlipCanvas) { h.flipCanvas(CanvasFlip.HORIZONTAL) },
    EditorCommand(CommandCatalog.FLIP_CANVAS_VERTICAL, enabled = h.canFlipCanvas) { h.flipCanvas(CanvasFlip.VERTICAL) },
    EditorCommand(CommandCatalog.CANVAS_ORIENTATION, run = h.canvasOrientation),
    EditorCommand(CommandCatalog.FLIP_VIEW_VERTICAL, selected = h.viewFlippedVertically, run = h.flipViewVertical),
    EditorCommand(CommandCatalog.CANVAS_SIZE, run = h.canvasSize),
    EditorCommand(CommandCatalog.CANVAS_FRAME, run = h.canvasFrame),
    EditorCommand(CommandCatalog.INFINITE_CANVAS, selected = h.infiniteCanvas, run = h.toggleInfiniteCanvas),
    EditorCommand(CommandCatalog.NEW_FOLDER, run = h.newFolder),
    EditorCommand(CommandCatalog.CLEAR_LAYER, run = h.clearLayer),
    EditorCommand(CommandCatalog.LAYER_COMPS, run = h.layerComps),
    EditorCommand(CommandCatalog.DELETE_EMPTY_LAYERS, run = h.deleteEmptyLayers),
    EditorCommand(CommandCatalog.DELETE_HIDDEN_LAYERS, run = h.deleteHiddenLayers),
    EditorCommand(CommandCatalog.HIDE_DRAFT_LAYERS, run = h.hideDraftLayers),
    EditorCommand(CommandCatalog.COLOR_PANEL, selected = { h.panelActive(EditorPanel.WHEEL) }, run = h.colorPanel),
    EditorCommand(CommandCatalog.EXPORT_PDF, run = h.exportPdf),
    EditorCommand(CommandCatalog.EXPORT_PAGE, run = h.exportPage),
    EditorCommand(CommandCatalog.EXPORT_PAGES, enabled = { h.exportPages != null }) { h.exportPages?.invoke() },
    EditorCommand(CommandCatalog.EXPORT_BUNDLE, run = h.exportBundle),
    // The filter dialog records the filter it applies, with its values; opening it is not a step.
    EditorCommand(CommandCatalog.IMAGE_FILTER, recordable = false) { h.filter(0) },
    EditorCommand(CommandCatalog.AUTO_ACTIONS, recordable = false, run = h.autoActions),
)

private fun targetCommands(h: EditorCommandHandlers): List<EditorCommand> = CommandCatalog.targetCommands.map { spec ->
    val target = h.target
    EditorCommand(spec.id, enabled = { target?.enabled(spec.id, h) == true }, selected = { target?.selected(spec.id, h) == true }) { target?.run(spec.id, h) }
}

private fun extraCommands(h: EditorCommandHandlers): List<EditorCommand> = app.inkloom.settings.ExtraCommandCatalog.commands.map { spec ->
    val target = h.extra
    EditorCommand(spec.id, enabled = { target?.enabled(spec.id, h) == true }, selected = { target?.selected(spec.id, h) == true }) { target?.run(spec.id, h) }
}

/**
 * One command per filter kind; the whole-pixel filters only on pixel-art pages. Running one opens
 * its dialog; the step is recorded when the dialog applies, with the values it applied.
 */
private fun filterCommands(h: EditorCommandHandlers): List<EditorCommand> = CommandCatalog.filterCommands.mapNotNull { spec ->
    val kind = spec.filterKind ?: return@mapNotNull null
    val pixelOnly = kind in RasterFilterPreset.FIRST_PIXEL_KIND..RasterFilterPreset.LAST_PIXEL_KIND
    EditorCommand(spec.id, enabled = { !pixelOnly || h.pixelArt() }, recordable = false) { h.filter(kind) }
}
