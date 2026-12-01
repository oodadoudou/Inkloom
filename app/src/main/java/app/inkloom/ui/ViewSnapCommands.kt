package app.inkloom.ui

import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.viewSnapSettings
import app.inkloom.settings.withViewSnap

/** The editor's settings, as the View menu's snap, grid and ruler bar commands read and change them. */
internal class ViewSnapHandlers(
    val settings: () -> AppSettings,
    val change: (AppSettings) -> Unit,
    val openGridSettings: () -> Unit,
)

/** CSP's View menu switch [id] flipped in [settings], or null for a command that is not a switch. */
internal fun toggledViewSnap(id: String, settings: AppSettings): AppSettings? = when (id) {
    CommandCatalog.SNAP_TO_RULER -> settings.copy(snapToRulers = !settings.snapToRulers)
    CommandCatalog.SNAP_TO_SPECIAL_RULER -> settings.withViewSnap { it.copy(snapToSpecialRuler = !it.snapToSpecialRuler) }
    // The manual: Snap to grid covers "grids shown on the canvas"; it does not show the grid.
    // withViewSnap first keeps a record from before it existed showing the grid it showed.
    CommandCatalog.SNAP_TO_GRID -> settings.withViewSnap { it }.copy(gridSnapEnabled = !settings.gridSnapEnabled)
    CommandCatalog.SHOW_GRID -> settings.withViewSnap { it.copy(showGrid = !it.showGrid) }
    CommandCatalog.RULER_BAR -> settings.withViewSnap { it.copy(rulerBar = !it.rulerBar) }
    CommandCatalog.SELECTION_BORDER -> settings.withViewSnap { it.copy(selectionBorder = !it.selectionBorder) }
    CommandCatalog.SELECTION_LAUNCHER -> settings.withViewSnap { it.copy(selectionLauncher = !it.selectionLauncher) }
    CommandCatalog.CROP_MARKS -> settings.withViewSnap { it.copy(comicMarks = it.comicMarks.copy(cropMarks = !it.comicMarks.cropMarks)) }
    CommandCatalog.BLEED -> settings.withViewSnap { it.copy(comicMarks = it.comicMarks.copy(bleed = !it.comicMarks.bleed)) }
    CommandCatalog.INNER_BORDER -> settings.withViewSnap { it.copy(comicMarks = it.comicMarks.copy(innerBorder = !it.comicMarks.innerBorder)) }
    CommandCatalog.SAFETY_MARGIN -> settings.withViewSnap { it.copy(comicMarks = it.comicMarks.copy(safetyMargin = !it.comicMarks.safetyMargin)) }
    CommandCatalog.SNAP_TO_BORDERS -> settings.withViewSnap { it.copy(snapToBorders = !it.snapToBorders) }
    else -> null
}

/** Whether View menu switch [id] is on in [settings]. */
internal fun viewSnapOn(id: String, settings: AppSettings): Boolean = when (id) {
    CommandCatalog.SNAP_TO_RULER -> settings.snapToRulers
    CommandCatalog.SNAP_TO_SPECIAL_RULER -> settings.viewSnapSettings.snapToSpecialRuler
    CommandCatalog.SNAP_TO_GRID -> settings.gridSnapEnabled
    CommandCatalog.SHOW_GRID -> settings.viewSnapSettings.showGrid
    CommandCatalog.RULER_BAR -> settings.viewSnapSettings.rulerBar
    CommandCatalog.SELECTION_BORDER -> settings.viewSnapSettings.selectionBorder
    CommandCatalog.SELECTION_LAUNCHER -> settings.viewSnapSettings.selectionLauncher
    CommandCatalog.CROP_MARKS -> settings.viewSnapSettings.comicMarks.cropMarks
    CommandCatalog.BLEED -> settings.viewSnapSettings.comicMarks.bleed
    CommandCatalog.INNER_BORDER -> settings.viewSnapSettings.comicMarks.innerBorder
    CommandCatalog.SAFETY_MARGIN -> settings.viewSnapSettings.comicMarks.safetyMargin
    CommandCatalog.SNAP_TO_BORDERS -> settings.viewSnapSettings.snapToBorders
    else -> false
}

/** One command per entry of [CommandCatalog.viewCommands]; each switch lights while it is on. */
internal fun viewSnapCommands(handlers: ViewSnapHandlers?): List<EditorCommand> = (CommandCatalog.viewCommands + CommandCatalog.comicViewCommands).map { spec ->
    EditorCommand(spec.id, enabled = { handlers != null }, selected = { handlers?.let { viewSnapOn(spec.id, it.settings()) } == true }) {
        val h = handlers ?: return@EditorCommand
        if (spec.id == CommandCatalog.GRID_SETTINGS) h.openGridSettings() else toggledViewSnap(spec.id, h.settings())?.let(h.change)
    }
}

/**
 * The older switch shortcuts, pressed or held: the on-canvas ruler, the grid (View > Grid) and the
 * alignment guides. Holding turns one on until the key is let go ([viewToggleReleased]).
 */
internal fun viewToggleShortcut(action: app.inkloom.settings.ShortcutAction, hold: Boolean, settings: AppSettings, modes: EditorModes): AppSettings? = when (action) {
    app.inkloom.settings.ShortcutAction.TOGGLE_RULER -> {
        if (hold) modes.rulerBeforeShortcut = settings.rulerEnabled
        settings.copy(rulerEnabled = hold || !settings.rulerEnabled)
    }
    app.inkloom.settings.ShortcutAction.TOGGLE_GRID_SNAP -> {
        val shown = settings.viewSnapSettings.showGrid
        if (hold) modes.gridBeforeShortcut = shown
        settings.withViewSnap { it.copy(showGrid = hold || !shown) }
    }
    app.inkloom.settings.ShortcutAction.TOGGLE_ALIGNMENT_GUIDES -> {
        if (hold) modes.guidesBeforeShortcut = settings.alignmentGuidesEnabled
        settings.copy(alignmentGuidesEnabled = hold || !settings.alignmentGuidesEnabled)
    }
    else -> null
}

/** [settings] as they were before a held switch shortcut, once its key is let go. */
internal fun viewToggleReleased(action: app.inkloom.settings.ShortcutAction, settings: AppSettings, modes: EditorModes): AppSettings? = when (action) {
    app.inkloom.settings.ShortcutAction.TOGGLE_RULER -> settings.copy(rulerEnabled = modes.rulerBeforeShortcut)
    app.inkloom.settings.ShortcutAction.TOGGLE_GRID_SNAP -> settings.withViewSnap { it.copy(showGrid = modes.gridBeforeShortcut) }
    app.inkloom.settings.ShortcutAction.TOGGLE_ALIGNMENT_GUIDES -> settings.copy(alignmentGuidesEnabled = modes.guidesBeforeShortcut)
    else -> null
}
