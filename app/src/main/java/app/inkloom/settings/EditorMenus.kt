package app.inkloom.settings

import app.inkloom.document.DocumentKind
import app.inkloom.settings.CommandCatalog as C

/** Menu bar items that are not registry commands: settings pages, palettes and workspace dialogs. */
enum class MenuHostAction(val english: String, val chinese: String) {
    LIBRARY("Back to library", "返回图库"),
    CLEAR_HISTORY("Clear undo history…", "清除历史记录…"),
    PREFERENCES("Preferences…", "首选项…"),
    GESTURES("Gestures and input…", "手势与输入…"),
    PEN_PRESSURE("Pen pressure settings…", "笔压设置…"),
    BRUSH_PRESSURE("Brush pressure settings…", "笔刷压感设置…"),
    SHORTCUTS("Shortcut settings…", "快捷键设置…"),
    BACKUP("Backup and restore…", "备份与恢复…"),
    ABOUT("About Inkloom", "关于 Inkloom"),
    VIEWS("Views…", "视图…"),
    SAVE_LAYOUT("Save panel layout…", "保存面板布局…"),
    MANAGE_LAYOUTS("Manage panel layouts…", "管理面板布局…"),
    IMPORT_LAYOUT("Import workspace layout…", "导入工作区布局…"),
    EXPORT_LAYOUT("Export workspace layout…", "导出工作区布局…"),
    LOCK_LAYOUT("Lock layout", "锁定布局"),
}

sealed interface MenuEntry {
    /** A command of [CommandCatalog], run through the editor's registry like its button or key. */
    data class Command(val id: String) : MenuEntry
    /** Shows or hides a palette. */
    data class Panel(val panel: EditorPanel) : MenuEntry
    data class Workspace(val workspace: BuiltInWorkspace) : MenuEntry
    data class Host(val action: MenuHostAction) : MenuEntry
    data object Separator : MenuEntry
}

data class EditorMenu(val english: String, val chinese: String, val entries: List<MenuEntry>)

/**
 * The editor's menu bar, one definition for every editor: File, Edit, Image, Layer, Select, Ruler,
 * Filter, View, Window and Other, plus Animation for pictures. Each document kind sees only the
 * items that apply to it. Items reuse existing commands and dialogs; shortcuts are untouched.
 */
object EditorMenus {
    data class Context(val kind: DocumentKind, val comic: Boolean = false)

    private fun commands(vararg ids: String) = ids.map { if (it == "-") MenuEntry.Separator else MenuEntry.Command(it) }
    private val separator = listOf(MenuEntry.Separator)

    fun menus(context: Context): List<EditorMenu> {
        val notebook = context.kind == DocumentKind.NOTEBOOK
        val picture = context.kind.isPicture
        return listOfNotNull(
            EditorMenu("File", "文件", listOf(MenuEntry.Host(MenuHostAction.LIBRARY), MenuEntry.Separator) +
                commands(C.SAVE_DUPLICATE, C.SAVE_AS, C.REVERT, "-", C.EXPORT_PDF) +
                (if (notebook) commands(C.EXPORT_PAGE, C.EXPORT_PAGES) else emptyList()) +
                commands(C.EXPORT_BUNDLE, "-", C.IMPORT_SVG, C.EXPORT_SVG)),
            EditorMenu("Edit", "编辑", commands("UNDO", "REDO", "-", "CUT_SELECTION", "COPY_SELECTION", "PASTE_SELECTION", C.COPY_SELECTED_PIXELS, C.PASTE_KEEPING_SELECTION, "DELETE_SELECTION", "-",
                C.FILL_SELECTION, C.ADVANCED_FILL, C.TRANSFORM, C.FREE_TRANSFORM, "-", C.TRANSPARENT_COLOR, C.SWAP_COLORS, "-") +
                MenuEntry.Host(MenuHostAction.CLEAR_HISTORY) + commands(C.AUTO_ACTIONS)),
            EditorMenu("Image", "图像", commands(C.CANVAS_SIZE, C.CANVAS_FRAME, C.INFINITE_CANVAS, C.CANVAS_ORIENTATION, "-", C.ROTATE_CANVAS_CLOCKWISE,
                C.ROTATE_CANVAS_COUNTERCLOCKWISE, C.ROTATE_CANVAS_180, "-", C.FLIP_CANVAS_HORIZONTAL, C.FLIP_CANVAS_VERTICAL)),
            EditorMenu("Layer", "图层", commands("NEW_LAYER", C.NEW_FOLDER, C.NEW_VECTOR_LAYER, C.NEW_GRADIENT_LAYER, C.NEW_FILL_LAYER,
                C.NEW_TONE_LAYER, C.NEW_PAPER_LAYER, "-", C.DUPLICATE_LAYER, C.DELETE_LAYER, C.CLEAR_LAYER, "-", C.CLIP_LAYER, C.LOCK_LAYER,
                C.LOCK_TRANSPARENT, C.REFERENCE_LAYER, C.DRAFT_LAYER, "-", "MERGE_LAYER_DOWN", C.MERGE_SELECTED, C.MERGE_VISIBLE,
                C.MERGE_VISIBLE_COPY, C.FLATTEN, C.RASTERIZE, C.TRANSFER_TO_LOWER, "-", C.LAYER_COMPS, C.DELETE_EMPTY_LAYERS, C.DELETE_HIDDEN_LAYERS)),
            EditorMenu("Select", "选择", commands("SELECT_ALL", "DESELECT", C.RESELECT, C.INVERT_SELECTION, "-", C.EXPAND_SELECTION,
                C.SHRINK_SELECTION, C.EXPAND_SELECTION_1, C.SHRINK_SELECTION_1, C.FEATHER_SELECTION, C.COLOR_RANGE, "-", C.QUICK_MASK, C.SELECTION_FROM_LAYER, C.TO_SELECTION_LAYER,
                C.SELECTION_LAYER_TO_SELECTION, C.CLEAR_OUTSIDE, "-", C.SELECTION_BORDER, C.SELECTION_LAUNCHER)),
            EditorMenu("Ruler", "尺子", C.rulerFrameCommands.map { MenuEntry.Command(it.id) } + separator +
                commands(C.SNAP_TO_RULER, C.SNAP_TO_SPECIAL_RULER, C.TOGGLE_SPECIAL_RULER_SNAP)),
            EditorMenu("Filter", "滤镜", commands(C.IMAGE_FILTER, "-") +
                C.filterCommands.filter { it.category == ShortcutCategory.FILTERS }.map { MenuEntry.Command(it.id) }),
            EditorMenu("View", "视图", commands("ZOOM_IN", "ZOOM_OUT", "FIT_PAGE", "ACTUAL_SIZE", C.ZOOM_200, C.PRINT_SIZE, C.FIT_TO_NAVIGATOR, "-",
                "ROTATE_VIEW_LEFT", "ROTATE_VIEW_RIGHT", "RESET_VIEW_ROTATION", "FLIP_VIEW_HORIZONTAL", C.FLIP_VIEW_VERTICAL, C.RESET_DISPLAY, "-",
                C.SHOW_GRID, C.SNAP_TO_GRID, C.RULER_BAR, C.GRID_SETTINGS, "-", C.SHOW_PAPER, C.SHOW_TRANSPARENT_AREA, C.GREY_PREVIEW, C.GREY_BY_LUMINANCE, C.SCROLL_BAR,
                C.TRANSFORM_LAUNCHER, C.OBJECT_LAUNCHER, C.TEXT_LAUNCHER) +
                (if (context.comic) separator + C.comicViewCommands.map { MenuEntry.Command(it.id) } else emptyList()) +
                (if (picture) commands("-", C.EDITING_CEL_ONLY, C.CAMERA_FRAME) else emptyList())),
            if (picture) EditorMenu("Animation", "动画", C.animationCommands.map { MenuEntry.Command(it.id) }) else null,
            EditorMenu("Window", "窗口", EditorPanel.entries.filter { notebook || it != EditorPanel.PAGES }.map { MenuEntry.Panel(it) } + separator +
                listOf(BuiltInWorkspace.TWO_COLUMN, BuiltInWorkspace.STUDIO, BuiltInWorkspace.PHOTOSHOP, BuiltInWorkspace.PROCREATE,
                    BuiltInWorkspace.PAINTING, BuiltInWorkspace.READING).map { MenuEntry.Workspace(it) } + separator +
                listOf(MenuHostAction.VIEWS, MenuHostAction.SAVE_LAYOUT, MenuHostAction.MANAGE_LAYOUTS, MenuHostAction.IMPORT_LAYOUT,
                    MenuHostAction.EXPORT_LAYOUT, MenuHostAction.LOCK_LAYOUT).map { MenuEntry.Host(it) } +
                commands(C.RELOAD_WORKSPACE, C.WORKSPACE_IMPORT_SETTINGS)),
            EditorMenu("Other", "其他", listOf(MenuHostAction.PREFERENCES, MenuHostAction.GESTURES, MenuHostAction.PEN_PRESSURE,
                MenuHostAction.BRUSH_PRESSURE, MenuHostAction.SHORTCUTS).map { MenuEntry.Host(it) } + commands(C.MODIFIER_KEY_SETTINGS, "-") +
                listOf(MenuHostAction.BACKUP, MenuHostAction.ABOUT).map { MenuEntry.Host(it) }),
        )
    }
}
