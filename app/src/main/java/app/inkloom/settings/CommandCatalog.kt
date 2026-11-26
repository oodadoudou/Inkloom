package app.inkloom.settings

/**
 * One command a shortcut, a quick palette slot or an auto action can name: a [ShortcutAction],
 * a menu command, a filter or an auto action. Menu commands carry their own names.
 */
data class CommandSpec(
    val id: String,
    val category: ShortcutCategory,
    val english: String = "",
    val chinese: String = "",
    val action: ShortcutAction? = null,
    val filterKind: Int? = null,
    val autoActionId: String? = null,
)

/** Every command the editor registers, CSP's Shortcut Settings list. */
object CommandCatalog {
    const val CLEAR_LAYER = "layer.clear"
    const val NEW_FOLDER = "layer.newFolder"
    const val LAYER_COMPS = "layer.comps"
    const val DELETE_EMPTY_LAYERS = "layer.deleteEmpty"
    const val DELETE_HIDDEN_LAYERS = "layer.deleteHidden"
    const val HIDE_DRAFT_LAYERS = "layer.hideDrafts"
    const val INVERT_SELECTION = "selection.invert"
    const val FILL_SELECTION = "selection.fill"
    const val TRANSFORM = "selection.transform"
    const val FILL_TOOL = "tool.fill"
    const val ERASER = "tool.eraser"
    const val SWAP_COLORS = "color.swap"
    const val COLOR_PANEL = "panel.colors"
    const val FLIP_CANVAS_HORIZONTAL = "canvas.flipHorizontal"
    const val FLIP_CANVAS_VERTICAL = "canvas.flipVertical"
    const val CANVAS_ORIENTATION = "canvas.orientation"
    const val FLIP_VIEW_VERTICAL = "view.flipVertical"
    const val CANVAS_SIZE = "canvas.size"
    const val IMAGE_FILTER = "filters.open"
    const val EXPORT_PDF = "file.exportPdf"
    const val EXPORT_PAGE = "file.exportPage"
    const val EXPORT_PAGES = "file.exportPages"
    const val EXPORT_BUNDLE = "file.exportBundle"
    const val AUTO_ACTIONS = "actions.auto"
    private const val FILTER_PREFIX = "filter."
    private const val AUTO_PREFIX = "auto."

    fun filterId(kind: Int): String = "$FILTER_PREFIX$kind"
    fun autoActionCommandId(autoActionId: String): String = "$AUTO_PREFIX$autoActionId"

    /** The [ShortcutAction] behind [id], if it is one. */
    fun shortcutAction(id: String): ShortcutAction? =
        ShortcutAction.entries.firstOrNull { it.name == id && it != ShortcutAction.COMMAND }

    val shortcutCommands: List<CommandSpec> = ShortcutAction.entries.filter { it != ShortcutAction.COMMAND }
        .map { CommandSpec(it.name, it.category(), action = it) }

    val menuCommands: List<CommandSpec> = listOf(
        CommandSpec(ERASER, ShortcutCategory.TOOLS, "Eraser", "橡皮擦"),
        CommandSpec(FILL_TOOL, ShortcutCategory.TOOLS, "Fill", "填充"),
        CommandSpec(INVERT_SELECTION, ShortcutCategory.EDITING, "Invert selection", "反转选区"),
        CommandSpec(FILL_SELECTION, ShortcutCategory.EDITING, "Fill selection", "填充选区"),
        CommandSpec(TRANSFORM, ShortcutCategory.EDITING, "Transform", "变换"),
        CommandSpec(SWAP_COLORS, ShortcutCategory.EDITING, "Swap colors", "交换颜色"),
        CommandSpec(FLIP_CANVAS_HORIZONTAL, ShortcutCategory.CANVAS, "Flip canvas horizontally", "水平翻转画布"),
        CommandSpec(FLIP_CANVAS_VERTICAL, ShortcutCategory.CANVAS, "Flip canvas vertically", "垂直翻转画布"),
        CommandSpec(CANVAS_ORIENTATION, ShortcutCategory.CANVAS, "Rotate or flip canvas", "旋转／翻转画布"),
        CommandSpec(FLIP_VIEW_VERTICAL, ShortcutCategory.CANVAS, "Flip view vertically", "垂直翻转视图"),
        CommandSpec(CANVAS_SIZE, ShortcutCategory.CANVAS, "Canvas & resolution", "画布与分辨率"),
        CommandSpec(NEW_FOLDER, ShortcutCategory.LAYERS, "New folder", "新建文件夹"),
        CommandSpec(CLEAR_LAYER, ShortcutCategory.LAYERS, "Clear layer", "清除图层"),
        CommandSpec(LAYER_COMPS, ShortcutCategory.LAYERS, "Layer comps", "图层组合"),
        CommandSpec(DELETE_EMPTY_LAYERS, ShortcutCategory.LAYERS, "Delete empty layers", "删除空图层"),
        CommandSpec(DELETE_HIDDEN_LAYERS, ShortcutCategory.LAYERS, "Delete hidden layers", "删除隐藏图层"),
        CommandSpec(HIDE_DRAFT_LAYERS, ShortcutCategory.LAYERS, "Hide all draft layers", "隐藏所有草稿图层"),
        CommandSpec(COLOR_PANEL, ShortcutCategory.PANELS, "Colors", "颜色"),
        CommandSpec(EXPORT_PDF, ShortcutCategory.FILE, "Export PDF", "导出 PDF"),
        CommandSpec(EXPORT_PAGE, ShortcutCategory.FILE, "Export current page", "导出当前页"),
        CommandSpec(EXPORT_PAGES, ShortcutCategory.FILE, "Export all pages", "导出全部页面"),
        CommandSpec(EXPORT_BUNDLE, ShortcutCategory.FILE, "Export editable Inkloom package", "导出可编辑 Inkloom 文件"),
        CommandSpec(IMAGE_FILTER, ShortcutCategory.FILTERS, "Image filter", "图像滤镜"),
        CommandSpec(AUTO_ACTIONS, ShortcutCategory.AUTO_ACTIONS, "Auto actions", "自动动作"),
    )

    val filterCommands: List<CommandSpec> = (0..RasterFilterPreset.LAST_KIND)
        .map { CommandSpec(filterId(it), ShortcutCategory.FILTERS, filterKind = it) }

    /** Every command, with one per auto action in [autoActions]. */
    private val fixed: List<CommandSpec> = shortcutCommands + menuCommands + filterCommands
    private val fixedById: Map<String, CommandSpec> = fixed.associateBy(CommandSpec::id)

    private fun autoActionSpec(action: AutoAction) =
        CommandSpec(autoActionCommandId(action.id), ShortcutCategory.AUTO_ACTIONS, action.name, action.name, autoActionId = action.id)

    fun all(autoActions: List<AutoAction> = emptyList()): List<CommandSpec> = fixed + autoActions.map(::autoActionSpec)

    fun find(id: String, autoActions: List<AutoAction> = emptyList()): CommandSpec? =
        fixedById[id] ?: autoActions.firstOrNull { autoActionCommandId(it.id) == id }?.let(::autoActionSpec)
}
