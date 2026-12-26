package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import app.inkloom.document.LayerMaskCommand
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
    spec.english.isNotEmpty() -> language.text(spec.english, spec.chinese)
    else -> CommandCatalog.popupPanel(spec.id)?.let { editorPanelTitle(it, language) }
        ?: CommandCatalog.blendMode(spec.id)?.let { language.text("Blending mode: ", "混合模式：") + LayerBlendModeDisplayName.of(it, language) }
        ?: CommandCatalog.maskCommand(spec.id)?.let { maskCommandLabel(it, language) }
        ?: CommandCatalog.correctionKind(spec.id)?.let { language.text("New correction layer: ", "新建色调补偿图层：") + adjustmentName(it, language) }
        ?: spec.id
}

/** The layer mask menu's names, as commands. */
private fun maskCommandLabel(command: LayerMaskCommand, language: UiLanguage): String = when (command) {
    LayerMaskCommand.EDIT -> language.text("Edit layer mask", "编辑图层蒙版")
    LayerMaskCommand.REPLACE_SURFACE -> language.text("Replace layer mask", "替换图层蒙版")
    LayerMaskCommand.FILL_WHITE -> language.text("Mask: reveal all", "蒙版：全部显示")
    LayerMaskCommand.FILL_BLACK -> language.text("Mask: hide all", "蒙版：全部隐藏")
    LayerMaskCommand.CREATE_MASK_SELECTION -> language.text("Mask selection", "蒙版选区")
    LayerMaskCommand.CREATE_MASK_OUTSIDE_SELECTION -> language.text("Mask outside selection", "蒙版选区外")
    LayerMaskCommand.HIDE_SELECTION -> language.text("Mask: hide current selection", "蒙版：隐藏当前选区")
    LayerMaskCommand.REVEAL_SELECTION -> language.text("Mask: reveal current selection", "蒙版：显示当前选区")
    LayerMaskCommand.TOGGLE_ENABLED -> language.text("Enable / disable layer mask", "启用／停用图层蒙版")
    LayerMaskCommand.TOGGLE_LINKED -> language.text("Link / unlink mask", "链接／解除蒙版链接")
    LayerMaskCommand.TOGGLE_OVERLAY -> language.text("Show / hide mask overlay", "显示／隐藏蒙版覆盖")
    LayerMaskCommand.INVERT -> language.text("Invert layer mask", "反相图层蒙版")
    LayerMaskCommand.LOAD_AS_SELECTION -> language.text("Load mask as selection", "从蒙版载入选区")
    LayerMaskCommand.APPLY -> language.text("Apply layer mask", "应用图层蒙版")
    LayerMaskCommand.DELETE -> language.text("Delete layer mask", "删除图层蒙版")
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
    CommandCatalog.CANVAS_FRAME -> InkloomIcons.Crop
    CommandCatalog.INFINITE_CANVAS -> InkloomIcons.Expand
    CommandCatalog.NEW_FOLDER -> InkloomIcons.FolderAdd
    CommandCatalog.CLEAR_LAYER -> InkloomIcons.ClearAll
    CommandCatalog.LAYER_COMPS -> InkloomIcons.Layers
    CommandCatalog.COLOR_PANEL -> InkloomIcons.Wheel
    CommandCatalog.EXPORT_PDF, CommandCatalog.EXPORT_PAGE, CommandCatalog.EXPORT_PAGES, CommandCatalog.EXPORT_BUNDLE -> InkloomIcons.Download
    CommandCatalog.AUTO_ACTIONS -> InkloomIcons.Actions
    CommandCatalog.AUTO_SELECT_TOOL -> InkloomIcons.MagicWand
    CommandCatalog.OBJECT_TOOL -> InkloomIcons.ObjectPick
    CommandCatalog.FILL_OR_GRADIENT_TOOL -> InkloomIcons.Gradient
    CommandCatalog.CORRECT_LINE_TOOL -> InkloomIcons.CorrectLine
    CommandCatalog.MOVE_LAYER_TOOL -> InkloomIcons.MoveLayer
    CommandCatalog.SELECT_LAYER_TOOL -> InkloomIcons.Layers
    CommandCatalog.FIGURE_CYCLE_TOOL -> InkloomIcons.Shape
    in app.inkloom.settings.FigureInputCommands.ids -> InkloomIcons.Shape
    CommandCatalog.BRUSH_CYCLE_TOOL -> InkloomIcons.Brush
    CommandCatalog.REFER_MULTIPLE -> InkloomIcons.Layers
    CommandCatalog.LAYER_COLOR -> InkloomIcons.Colors
    CommandCatalog.TOGGLE_SPECIAL_RULER_SNAP -> InkloomIcons.Ruler
    CommandCatalog.SNAP_TO_RULER -> InkloomIcons.SnapRuler
    CommandCatalog.SNAP_TO_SPECIAL_RULER -> InkloomIcons.SnapSpecialRuler
    CommandCatalog.SNAP_TO_GRID -> InkloomIcons.SnapGrid
    CommandCatalog.SHOW_GRID -> InkloomIcons.GridLines
    CommandCatalog.RULER_BAR -> InkloomIcons.RulerBar
    CommandCatalog.GRID_SETTINGS -> InkloomIcons.Sliders
    CommandCatalog.FIT_TO_NAVIGATOR -> InkloomIcons.Target
    CommandCatalog.PRINT_SIZE, CommandCatalog.ZOOM_200 -> InkloomIcons.Square
    CommandCatalog.RESET_DISPLAY -> InkloomIcons.Rotate
    CommandCatalog.SCROLL_BAR -> InkloomIcons.MoreVertical
    CommandCatalog.SHOW_VECTOR_PATHS -> InkloomIcons.Pen
    CommandCatalog.SHOW_TONE_AREA -> InkloomIcons.Tone
    CommandCatalog.SHOW_PLAYBACK_FPS -> InkloomIcons.Film
    CommandCatalog.SHOW_ON_SCREEN_AREA -> InkloomIcons.Square
    CommandCatalog.SHOW_TRANSPARENT_AREA -> InkloomIcons.Square
    CommandCatalog.GREY_PREVIEW, CommandCatalog.GREY_BY_LUMINANCE -> InkloomIcons.Grey
    CommandCatalog.ON_SCREEN_AREA_SETTINGS -> InkloomIcons.Sliders
    CommandCatalog.CROP_MARKS -> InkloomIcons.Frame
    CommandCatalog.CROP_MARK_SETTINGS -> InkloomIcons.Book
    CommandCatalog.SNAP_TO_BORDERS -> InkloomIcons.SnapRuler
    CommandCatalog.TRANSPARENT_COLOR -> InkloomIcons.GridDense
    CommandCatalog.RESELECT, CommandCatalog.SELECTION_FROM_LAYER -> InkloomIcons.SelectArea
    CommandCatalog.COPY_SELECTED_PIXELS -> InkloomIcons.Copy
    CommandCatalog.PASTE_KEEPING_SELECTION -> InkloomIcons.Paste
    CommandCatalog.EXPAND_SELECTION, CommandCatalog.EXPAND_SELECTION_1 -> InkloomIcons.Expand
    CommandCatalog.SHRINK_SELECTION, CommandCatalog.SHRINK_SELECTION_1 -> InkloomIcons.ShrinkSelect
    CommandCatalog.SELECT_OVERLAPPING_VECTORS, CommandCatalog.SELECT_VECTORS_IN_AREA, CommandCatalog.SELECTION_BORDER -> InkloomIcons.SelectArea
    CommandCatalog.SELECTION_LAUNCHER -> InkloomIcons.More
    CommandCatalog.TO_SELECTION_LAYER, CommandCatalog.SELECTION_LAYER_TO_SELECTION -> InkloomIcons.SelectArea
    CommandCatalog.ADVANCED_FILL -> InkloomIcons.Fill
    CommandCatalog.FEATHER_SELECTION, CommandCatalog.LAYER_OPACITY_DOWN, CommandCatalog.LAYER_OPACITY_UP -> InkloomIcons.Drop
    CommandCatalog.BRUSH_DENSITY_DOWN, CommandCatalog.PARTICLE_DENSITY_DOWN -> InkloomIcons.Minus
    CommandCatalog.BRUSH_DENSITY_UP, CommandCatalog.PARTICLE_DENSITY_UP -> InkloomIcons.Plus
    CommandCatalog.COLOR_RANGE -> InkloomIcons.Eyedropper
    CommandCatalog.QUICK_MASK -> InkloomIcons.Mask
    CommandCatalog.CLEAR_OUTSIDE -> InkloomIcons.Trim
    CommandCatalog.FREE_TRANSFORM, in app.inkloom.settings.TransformModeCommands.ids -> InkloomIcons.Transform
    CommandCatalog.ROTATE_CANVAS_CLOCKWISE, CommandCatalog.ROTATE_CANVAS_COUNTERCLOCKWISE, CommandCatalog.ROTATE_CANVAS_180 -> InkloomIcons.Rotate
    CommandCatalog.CLIP_LAYER -> InkloomIcons.Cut
    CommandCatalog.LOCK_LAYER, CommandCatalog.LOCK_TRANSPARENT -> InkloomIcons.Lock
    CommandCatalog.REFERENCE_LAYER -> InkloomIcons.Bulb
    CommandCatalog.DRAFT_LAYER -> InkloomIcons.Pencil
    CommandCatalog.GROUP_LAYERS -> InkloomIcons.FolderAdd
    CommandCatalog.UNGROUP_LAYERS -> InkloomIcons.Folder
    CommandCatalog.DUPLICATE_LAYER -> InkloomIcons.Copy
    CommandCatalog.DELETE_LAYER -> InkloomIcons.Trash
    CommandCatalog.MERGE_SELECTED, CommandCatalog.MERGE_VISIBLE, CommandCatalog.MERGE_VISIBLE_COPY, CommandCatalog.FLATTEN,
    CommandCatalog.TRANSFER_TO_LOWER -> InkloomIcons.Merge
    CommandCatalog.RELOAD_WORKSPACE -> InkloomIcons.Reset
    CommandCatalog.WORKSPACE_IMPORT_SETTINGS -> InkloomIcons.Workspace
    CommandCatalog.NEW_VECTOR_LAYER -> InkloomIcons.Gesture
    CommandCatalog.NEW_GRADIENT_LAYER -> InkloomIcons.Gradient
    CommandCatalog.NEW_FILL_LAYER -> InkloomIcons.Fill
    CommandCatalog.NEW_TONE_LAYER -> InkloomIcons.Tone
    CommandCatalog.NEW_PAPER_LAYER -> InkloomIcons.PaperLayer
    CommandCatalog.RASTERIZE -> InkloomIcons.Image
    CommandCatalog.SHOW_LAYER -> InkloomIcons.Eye
    CommandCatalog.ANIMATION_PLAY_STOP -> InkloomIcons.Play
    CommandCatalog.ANIMATION_GO_TO_START -> InkloomIcons.SkipStart
    CommandCatalog.ANIMATION_GO_TO_END -> InkloomIcons.SkipEnd
    CommandCatalog.ANIMATION_PREVIOUS_FRAME -> InkloomIcons.FramePrevious
    CommandCatalog.ANIMATION_NEXT_FRAME -> InkloomIcons.FrameNext
    CommandCatalog.ANIMATION_LOOP_PLAY -> InkloomIcons.Loop
    CommandCatalog.ANIMATION_RENAME_TIMELINE_ORDER, CommandCatalog.ANIMATION_RENAME_LAYER_ORDER -> InkloomIcons.Sort
    CommandCatalog.ANIMATION_ONION_SKIN -> InkloomIcons.Layers
    CommandCatalog.ANIMATION_LIGHT_TABLE, CommandCatalog.ANIMATION_LIGHT_TABLE_REGISTER -> InkloomIcons.Bulb
    CommandCatalog.ANIMATION_LIGHT_TABLE_CLEAR -> InkloomIcons.Trash
    CommandCatalog.ANIMATION_CHECK_CEL_MOTION -> InkloomIcons.Keyboard
    CommandCatalog.ANIMATION_LIGHT_TABLE_TOOL -> InkloomIcons.Move
    CommandCatalog.ANIMATION_EDIT_TIMELINE_TOOL -> InkloomIcons.Timeline
    CommandCatalog.ANIMATION_LOCK_CEL -> InkloomIcons.Lock
    CommandCatalog.ANIMATION_REGISTER_ONION -> InkloomIcons.Layers
    CommandCatalog.ANIMATION_ENABLE_KEYFRAMES, CommandCatalog.ANIMATION_ADD_KEYFRAME, CommandCatalog.ANIMATION_DELETE_KEYFRAME,
    CommandCatalog.ANIMATION_KEY_HOLD, CommandCatalog.ANIMATION_KEY_LINEAR, CommandCatalog.ANIMATION_KEY_SMOOTH,
    CommandCatalog.ANIMATION_EDIT_KEYED_LAYER -> InkloomIcons.Timeline
    CommandCatalog.ANIMATION_PREVIOUS_KEYFRAME -> InkloomIcons.FramePrevious
    CommandCatalog.ANIMATION_NEXT_KEYFRAME -> InkloomIcons.FrameNext
    CommandCatalog.ANIMATION_GO_TO_FRAME -> InkloomIcons.Target
    else -> when {
        animationMenuIcon(spec.id) != null -> animationMenuIcon(spec.id)!!
        spec.autoActionId != null -> InkloomIcons.Actions
        CommandCatalog.popupPanel(spec.id) != null -> editorPanelIcon(CommandCatalog.popupPanel(spec.id)!!)
        CommandCatalog.maskCommand(spec.id) != null -> InkloomIcons.Mask
        CommandCatalog.correctionKind(spec.id) != null -> InkloomIcons.Properties
        CommandCatalog.rulerAction(spec.id) != null -> InkloomIcons.Ruler
        CommandCatalog.frameAction(spec.id) != null -> InkloomIcons.Frame
        CommandCatalog.blendMode(spec.id) != null -> InkloomIcons.Layers
        else -> InkloomIcons.Filter
    }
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
