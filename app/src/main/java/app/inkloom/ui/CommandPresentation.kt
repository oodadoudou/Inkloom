package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.CommandSpec
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

private val filterNames: Map<UiLanguage, List<String>> by lazy { UiLanguage.entries.associateWith { rasterFilterNames(it::text) } }

/** A command's name in [language]. */
internal fun commandLabel(spec: CommandSpec, settings: AppSettings, language: UiLanguage): String = when {
    spec.action != null -> shortcutActionDisplayLabel(spec.action, settings, language)
    spec.filterKind != null -> filterNames[language]?.getOrNull(spec.filterKind) ?: spec.id
    else -> language.text(spec.english, spec.chinese)
}

/** A command's icon; [swapped] gives the eraser slot its brush face. */
internal fun commandIcon(spec: CommandSpec, swapped: Boolean = false): ImageVector = spec.action?.let(::shortcutIcon) ?: when (spec.id) {
    CommandCatalog.ERASER -> if (swapped) InkloomIcons.Brush else InkloomIcons.Eraser
    CommandCatalog.FILL_TOOL, CommandCatalog.FILL_SELECTION -> InkloomIcons.Fill
    CommandCatalog.INVERT_SELECTION -> InkloomIcons.SelectArea
    CommandCatalog.TRANSFORM -> InkloomIcons.Transform
    CommandCatalog.SWAP_COLORS -> InkloomIcons.Swap
    CommandCatalog.FLIP_CANVAS_HORIZONTAL, CommandCatalog.FLIP_CANVAS_VERTICAL -> InkloomIcons.Flip
    CommandCatalog.CANVAS_ORIENTATION -> InkloomIcons.Rotate
    CommandCatalog.FLIP_VIEW_VERTICAL -> InkloomIcons.FlipVertical
    CommandCatalog.CANVAS_SIZE -> InkloomIcons.Expand
    CommandCatalog.NEW_FOLDER -> InkloomIcons.FolderAdd
    CommandCatalog.CLEAR_LAYER -> InkloomIcons.ClearAll
    CommandCatalog.LAYER_COMPS -> InkloomIcons.Layers
    CommandCatalog.COLOR_PANEL -> InkloomIcons.Wheel
    CommandCatalog.EXPORT_PDF, CommandCatalog.EXPORT_PAGE, CommandCatalog.EXPORT_PAGES, CommandCatalog.EXPORT_BUNDLE -> InkloomIcons.Download
    CommandCatalog.AUTO_ACTIONS -> InkloomIcons.Actions
    else -> if (spec.autoActionId != null) InkloomIcons.Actions else InkloomIcons.Filter
}

private fun shortcutIcon(action: ShortcutAction): ImageVector = when (action) {
    ShortcutAction.PEN_OR_PENCIL_GROUP, ShortcutAction.PEN_GROUP -> InkloomIcons.Pen
    ShortcutAction.PENCIL_GROUP -> InkloomIcons.Nib
    ShortcutAction.BRUSH_GROUP -> InkloomIcons.Brush
    ShortcutAction.TOGGLE_ERASER -> InkloomIcons.Eraser
    ShortcutAction.BLEND_TOOL -> InkloomIcons.Smudge
    ShortcutAction.HIGHLIGHTER_TOOL -> InkloomIcons.Marker
    ShortcutAction.SELECT_TOOL -> InkloomIcons.Lasso
    ShortcutAction.HAND_TOOL -> InkloomIcons.Move
    ShortcutAction.ZOOM_VIEW_TOOL -> InkloomIcons.Search
    ShortcutAction.ROTATE_VIEW_TOOL, ShortcutAction.ROTATE_VIEW_LEFT, ShortcutAction.ROTATE_VIEW_RIGHT -> InkloomIcons.Rotate
    ShortcutAction.EYEDROPPER_TOOL, ShortcutAction.OBTAIN_SCREEN_COLOR -> InkloomIcons.Eyedropper
    ShortcutAction.SHAPE_TOOL -> InkloomIcons.Shape
    ShortcutAction.TEXT_TOOL -> InkloomIcons.Text
    ShortcutAction.NOTE_TOOL -> InkloomIcons.Note
    ShortcutAction.LINK_TOOL -> InkloomIcons.Link
    ShortcutAction.IMAGE_TOOL -> InkloomIcons.Image
    ShortcutAction.LASER_TOOL -> InkloomIcons.Laser
    ShortcutAction.BRUSH_SIZE_DECREASE, ShortcutAction.ZOOM_OUT -> InkloomIcons.Minus
    ShortcutAction.BRUSH_SIZE_INCREASE, ShortcutAction.ZOOM_IN -> InkloomIcons.Plus
    ShortcutAction.OPACITY_DECREASE, ShortcutAction.OPACITY_INCREASE -> InkloomIcons.Drop
    ShortcutAction.PREVIOUS_BRUSH, ShortcutAction.PREVIOUS_PAGE -> InkloomIcons.ChevronLeft
    ShortcutAction.NEXT_BRUSH, ShortcutAction.NEXT_PAGE, ShortcutAction.PAGE_FORWARD -> InkloomIcons.ChevronRight
    ShortcutAction.CUT_SELECTION -> InkloomIcons.Cut
    ShortcutAction.COPY_SELECTION, ShortcutAction.PASTE_SELECTION, ShortcutAction.PASTE_SELECTION_AT_VIEW -> InkloomIcons.Copy
    ShortcutAction.DELETE_SELECTION -> InkloomIcons.Trash
    ShortcutAction.SELECT_ALL -> InkloomIcons.SelectArea
    ShortcutAction.DESELECT -> InkloomIcons.Deselect
    ShortcutAction.UNDO -> InkloomIcons.Undo
    ShortcutAction.REDO -> InkloomIcons.Redo
    ShortcutAction.NEW_LAYER -> InkloomIcons.Plus
    ShortcutAction.MERGE_LAYER_DOWN -> InkloomIcons.Merge
    ShortcutAction.SELECT_LAYER_ABOVE -> InkloomIcons.ArrowUp
    ShortcutAction.SELECT_LAYER_BELOW -> InkloomIcons.ArrowDown
    ShortcutAction.FIT_PAGE -> InkloomIcons.Target
    ShortcutAction.ACTUAL_SIZE -> InkloomIcons.Square
    ShortcutAction.FIT_WIDTH -> InkloomIcons.Expand
    ShortcutAction.RESET_VIEW_ROTATION -> InkloomIcons.Reset
    ShortcutAction.FLIP_VIEW_HORIZONTAL -> InkloomIcons.Flip
    ShortcutAction.TOGGLE_RULER -> InkloomIcons.Ruler
    ShortcutAction.TOGGLE_GRID_SNAP -> InkloomIcons.GridLines
    ShortcutAction.TOGGLE_ALIGNMENT_GUIDES -> InkloomIcons.AlignCenter
    ShortcutAction.PAGE_BACK -> InkloomIcons.Back
    ShortcutAction.TOGGLE_BRUSH_PANEL -> InkloomIcons.Brushes
    ShortcutAction.TOGGLE_LAYER_PANEL -> InkloomIcons.Layers
    ShortcutAction.TOGGLE_PANELS -> InkloomIcons.Workspace
    ShortcutAction.SAVE_CHECKPOINT -> InkloomIcons.Save
    ShortcutAction.QUICK_SLOT_1, ShortcutAction.QUICK_SLOT_2, ShortcutAction.QUICK_SLOT_3, ShortcutAction.QUICK_SLOT_4,
    ShortcutAction.QUICK_SLOT_5, ShortcutAction.QUICK_SLOT_6, ShortcutAction.QUICK_SLOT_7, ShortcutAction.QUICK_SLOT_8 -> InkloomIcons.Star
    ShortcutAction.PREVIOUS_CEL, ShortcutAction.NEXT_CEL, ShortcutAction.NEW_CEL -> InkloomIcons.Film
    ShortcutAction.COMMAND -> InkloomIcons.Actions
}

/** The quick palette's slices from the chosen [ids]; empty slots and commands not available here are left out. */
@Composable
internal fun quickPaletteItems(ids: List<String>, registry: CommandRegistry, settings: AppSettings): List<QuickPaletteItem> {
    val language = LocalUiLanguage.current
    return ids.mapNotNull { id ->
        val command = registry[id] ?: return@mapNotNull null
        val spec = CommandCatalog.find(id, settings.autoActions) ?: return@mapNotNull null
        val swapped = command.swapped()
        val name = if (swapped && id == CommandCatalog.ERASER) language.text("Brush", "画笔") else commandLabel(spec, settings, language)
        QuickPaletteItem(commandIcon(spec, swapped), name, command.selected()) { registry.run(id) }
    }
}
