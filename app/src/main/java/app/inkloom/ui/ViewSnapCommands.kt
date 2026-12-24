package app.inkloom.ui

import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.viewSnapSettings
import app.inkloom.settings.withViewSnap

/** The editor's settings, as the View menu's snap, grid and ruler bar commands read and change them. */
internal class ViewSnapHandlers(
    val settings: () -> AppSettings,
    val change: (AppSettings) -> Unit,
    /** View > Crop marks/Inner border settings: the comic page setup. */
    val openPageSetup: () -> Unit = {},
    /** View > Print size, 200% and Reset display. */
    val display: ViewDisplayActions? = null,
    val openGridSettings: () -> Unit,
)

/** View menu switch [id] flipped in [settings], or null for a command that is not a switch. */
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
    CommandCatalog.CROP_MARKS -> settings.withViewSnap { it.copy(cropMarksInnerBorder = !it.cropMarksInnerBorder) }
    CommandCatalog.SNAP_TO_BORDERS -> settings.withViewSnap { it.copy(snapToBorders = !it.snapToBorders) }
    CommandCatalog.SNAP_ONLY_FRAME_BORDER -> settings.withViewSnap { it.copy(snapOnlyFrameBorder = !it.snapOnlyFrameBorder) }
    CommandCatalog.SHOW_SNAP_GUIDES -> settings.withViewSnap { it.copy(showSnapGuides = !it.showSnapGuides) }
    CommandCatalog.SNAP_BETWEEN_OBJECTS -> settings.withViewSnap { it.copy(snapBetweenObjects = !it.snapBetweenObjects) }
    CommandCatalog.SNAP_BETWEEN_POINTS -> settings.withViewSnap { it.copy(snapBetweenControlPoints = !it.snapBetweenControlPoints) }
    CommandCatalog.FIT_TO_NAVIGATOR -> settings.withViewSnap { it.copy(fitToNavigator = !it.fitToNavigator) }
    CommandCatalog.SCROLL_BAR -> settings.withViewSnap { it.copy(scrollBar = !it.scrollBar) }
    CommandCatalog.SHOW_VECTOR_PATHS -> settings.withViewSnap { it.copy(vectorPaths = !it.vectorPaths) }
    CommandCatalog.SHOW_TONE_AREA -> settings.withViewSnap { it.copy(toneArea = !it.toneArea) }
    CommandCatalog.SHOW_PLAYBACK_FPS -> settings.withViewSnap { it.copy(playbackFps = !it.playbackFps) }
    CommandCatalog.SHOW_ON_SCREEN_AREA -> settings.withViewSnap { it.copy(onScreenArea = !it.onScreenArea) }
    CommandCatalog.SHOW_TRANSPARENT_AREA -> settings.withViewSnap { it.copy(transparentArea = !it.transparentArea) }
    CommandCatalog.SAFETY_MARGIN -> settings.withViewSnap { it.copy(safetyMargin = !it.safetyMargin) }
    CommandCatalog.SHOW_PAPER -> settings.withViewSnap { it.copy(paper = !it.paper) }
    CommandCatalog.GREY_PREVIEW -> settings.withViewSnap { it.copy(greyPreview = !it.greyPreview) }
    CommandCatalog.GREY_BY_LUMINANCE -> settings.withViewSnap { it.copy(greyByLuminance = !it.greyByLuminance) }
    CommandCatalog.TRANSFORM_LAUNCHER -> settings.withViewSnap { it.copy(transformLauncher = !it.transformLauncher) }
    CommandCatalog.OBJECT_LAUNCHER -> settings.withViewSnap { it.copy(objectLauncher = !it.objectLauncher) }
    CommandCatalog.TEXT_LAUNCHER -> settings.withViewSnap { it.copy(textLauncher = !it.textLauncher) }
    CommandCatalog.EDITING_CEL_ONLY -> settings.withViewSnap { it.copy(editingCelOnly = !it.editingCelOnly) }
    CommandCatalog.CAMERA_FRAME -> settings.withViewSnap { it.copy(cameraFrame = !it.cameraFrame) }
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
    CommandCatalog.CROP_MARKS -> settings.viewSnapSettings.cropMarksInnerBorder
    CommandCatalog.SNAP_TO_BORDERS -> settings.viewSnapSettings.snapToBorders
    CommandCatalog.SNAP_ONLY_FRAME_BORDER -> settings.viewSnapSettings.snapOnlyFrameBorder
    CommandCatalog.SHOW_SNAP_GUIDES -> settings.viewSnapSettings.showSnapGuides
    CommandCatalog.SNAP_BETWEEN_OBJECTS -> settings.viewSnapSettings.snapBetweenObjects
    CommandCatalog.SNAP_BETWEEN_POINTS -> settings.viewSnapSettings.snapBetweenControlPoints
    CommandCatalog.FIT_TO_NAVIGATOR -> settings.viewSnapSettings.fitToNavigator
    CommandCatalog.SCROLL_BAR -> settings.viewSnapSettings.scrollBar
    CommandCatalog.SHOW_VECTOR_PATHS -> settings.viewSnapSettings.vectorPaths
    CommandCatalog.SHOW_TONE_AREA -> settings.viewSnapSettings.toneArea
    CommandCatalog.SHOW_PLAYBACK_FPS -> settings.viewSnapSettings.playbackFps
    CommandCatalog.SHOW_ON_SCREEN_AREA -> settings.viewSnapSettings.onScreenArea
    CommandCatalog.SHOW_TRANSPARENT_AREA -> settings.viewSnapSettings.transparentArea
    CommandCatalog.SAFETY_MARGIN -> settings.viewSnapSettings.safetyMargin
    CommandCatalog.SHOW_PAPER -> settings.viewSnapSettings.paper
    CommandCatalog.GREY_PREVIEW -> settings.viewSnapSettings.greyPreview
    CommandCatalog.GREY_BY_LUMINANCE -> settings.viewSnapSettings.greyByLuminance
    CommandCatalog.TRANSFORM_LAUNCHER -> settings.viewSnapSettings.transformLauncher
    CommandCatalog.OBJECT_LAUNCHER -> settings.viewSnapSettings.objectLauncher
    CommandCatalog.TEXT_LAUNCHER -> settings.viewSnapSettings.textLauncher
    CommandCatalog.EDITING_CEL_ONLY -> settings.viewSnapSettings.editingCelOnly
    CommandCatalog.CAMERA_FRAME -> settings.viewSnapSettings.cameraFrame
    else -> false
}

/** One command per entry of [CommandCatalog.viewCommands]; each switch lights while it is on. */
internal fun viewSnapCommands(handlers: ViewSnapHandlers?): List<EditorCommand> = (CommandCatalog.viewCommands + CommandCatalog.comicViewCommands).map { spec ->
    EditorCommand(spec.id, enabled = { handlers != null }, selected = { handlers?.let { viewSnapOn(spec.id, it.settings()) } == true }) {
        val h = handlers ?: return@EditorCommand
        when (spec.id) {
            CommandCatalog.GRID_SETTINGS -> h.openGridSettings()
            CommandCatalog.CROP_MARK_SETTINGS -> h.openPageSetup()
            else -> if (h.display?.run(spec.id) != true) toggledViewSnap(spec.id, h.settings())?.let(h.change)
        }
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

/** View menu commands that change the display at once: Print size, 200% and Reset display; [run] says whether [id] was one. */
internal class ViewDisplayActions(val printSize: () -> Unit, val zoom200: () -> Unit, val resetDisplay: () -> Unit, val fitToNavigator: () -> Unit = {}) {
    fun run(id: String): Boolean = when (id) {
        CommandCatalog.PRINT_SIZE -> { printSize(); true }
        CommandCatalog.ZOOM_200 -> { zoom200(); true }
        CommandCatalog.RESET_DISPLAY -> { resetDisplay(); true }
        CommandCatalog.ON_SCREEN_AREA_SETTINGS -> { ViewSnapState.onScreenSettingsOpen = true; true }
        else -> false
    }
}
