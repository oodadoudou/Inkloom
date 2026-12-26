package app.inkloom.settings

import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerMaskCommand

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

/** Every command the editor registers: the Shortcut Settings list. */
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
    const val CANVAS_FRAME = "canvas.frame"
    const val INFINITE_CANVAS = "canvas.infinite"
    const val IMAGE_FILTER = "filters.open"
    const val EXPORT_PDF = "file.exportPdf"
    const val EXPORT_PAGE = "file.exportPage"
    const val EXPORT_PAGES = "file.exportPages"
    const val EXPORT_BUNDLE = "file.exportBundle"
    const val AUTO_ACTIONS = "actions.auto"
    const val CLIP_LAYER = "layer.clip"
    const val LOCK_LAYER = "layer.lock"
    const val LOCK_TRANSPARENT = "layer.lockTransparent"
    const val REFERENCE_LAYER = "layer.reference"
    const val DRAFT_LAYER = "layer.draft"
    const val GROUP_LAYERS = "layer.group"
    const val UNGROUP_LAYERS = "layer.ungroup"
    const val DUPLICATE_LAYER = "layer.duplicate"
    const val DELETE_LAYER = "layer.delete"
    const val MERGE_SELECTED = "layer.mergeSelected"
    const val MERGE_VISIBLE = "layer.mergeVisible"
    const val MERGE_VISIBLE_COPY = "layer.mergeVisibleCopy"
    const val FLATTEN = "layer.flatten"
    const val TRANSFER_TO_LOWER = "layer.transferDown"
    const val SELECTION_FROM_LAYER = "layer.selectContents"
    const val TO_SELECTION_LAYER = "selection.toSelectionLayer"
    const val SELECTION_LAYER_TO_SELECTION = "layer.selectionLayerToSelection"
    const val LAYER_OPACITY_DOWN = "layer.opacityDown"
    const val LAYER_OPACITY_UP = "layer.opacityUp"
    const val EXPAND_SELECTION = "selection.expand"
    const val FEATHER_SELECTION = "selection.feather"
    const val RESELECT = "selection.reselect"
    const val QUICK_MASK = "selection.quickMask"
    const val COLOR_RANGE = "selection.colorRange"
    const val CLEAR_OUTSIDE = "selection.clearOutside"
    const val FREE_TRANSFORM = "selection.freeTransform"
    const val ROTATE_CANVAS_CLOCKWISE = "canvas.rotateClockwise"
    const val ROTATE_CANVAS_COUNTERCLOCKWISE = "canvas.rotateCounterclockwise"
    const val ROTATE_CANVAS_180 = "canvas.rotate180"
    const val TRANSPARENT_COLOR = "color.transparent"
    const val AUTO_SELECT_TOOL = "tool.autoSelect"
    const val OBJECT_TOOL = "tool.object"
    const val FILL_OR_GRADIENT_TOOL = "tool.fillGradient"
    const val CORRECT_LINE_TOOL = "tool.correctLine"
    const val MOVE_LAYER_TOOL = "tool.moveLayer"
    const val SELECT_LAYER_TOOL = "tool.selectLayer"
    const val FIGURE_CYCLE_TOOL = "tool.figureFrameRuler"
    const val BRUSH_CYCLE_TOOL = "tool.brushAirbrushDecoration"
    const val REFER_MULTIPLE = "fill.referMultiple"
    const val LAYER_COLOR = "layer.color"
    const val TOGGLE_SPECIAL_RULER_SNAP = "view.toggleSpecialRulerSnap"
    const val NEW_VECTOR_LAYER = "layer.newVector"
    const val NEW_GRADIENT_LAYER = "layer.newGradient"
    const val NEW_FILL_LAYER = "layer.newFill"
    const val NEW_TONE_LAYER = "layer.newTone"
    const val NEW_PAPER_LAYER = "layer.newPaper"
    const val RASTERIZE = "layer.rasterize"
    const val SHOW_LAYER = "layer.show"
    const val ANIMATION_PLAY_STOP = "animation.playStop"
    const val ANIMATION_GO_TO_START = "animation.goToStart"
    const val ANIMATION_GO_TO_END = "animation.goToEnd"
    const val ANIMATION_PREVIOUS_FRAME = "animation.previousFrame"
    const val ANIMATION_NEXT_FRAME = "animation.nextFrame"
    const val ANIMATION_LOOP_PLAY = "animation.loopPlay"
    const val ANIMATION_RENAME_TIMELINE_ORDER = "animation.renameTimelineOrder"
    const val ANIMATION_RENAME_LAYER_ORDER = "animation.renameLayerOrder"
    const val ANIMATION_ONION_SKIN = "animation.onionSkin"
    const val ANIMATION_LIGHT_TABLE = "animation.lightTable"
    const val ANIMATION_LIGHT_TABLE_REGISTER = "animation.lightTableRegister"
    const val ANIMATION_LIGHT_TABLE_CLEAR = "animation.lightTableClear"
    const val ANIMATION_CHECK_CEL_MOTION = "animation.checkCelMotion"
    const val ANIMATION_LIGHT_TABLE_TOOL = "animation.lightTableTool"
    const val ANIMATION_EDIT_TIMELINE_TOOL = "animation.editTimelineTool"
    const val ANIMATION_LOCK_CEL = "animation.lockCel"
    const val ANIMATION_REGISTER_ONION = "animation.registerOnionSkin"
    const val ANIMATION_ENABLE_KEYFRAMES = "animation.enableKeyframes"
    const val ANIMATION_ADD_KEYFRAME = "animation.addKeyframe"
    const val ANIMATION_DELETE_KEYFRAME = "animation.deleteKeyframe"
    const val ANIMATION_KEY_HOLD = "animation.keyHold"
    const val ANIMATION_KEY_LINEAR = "animation.keyLinear"
    const val ANIMATION_KEY_SMOOTH = "animation.keySmooth"
    const val ANIMATION_PREVIOUS_KEYFRAME = "animation.previousKeyframe"
    const val ANIMATION_NEXT_KEYFRAME = "animation.nextKeyframe"
    const val ANIMATION_GO_TO_FRAME = "animation.goToFrame"
    const val ANIMATION_EDIT_KEYED_LAYER = "animation.editKeyedLayer"
    const val BRUSH_DENSITY_DOWN = "brush.densityDown"
    const val BRUSH_DENSITY_UP = "brush.densityUp"
    const val PARTICLE_DENSITY_DOWN = "brush.particleDensityDown"
    const val PARTICLE_DENSITY_UP = "brush.particleDensityUp"
    // View menu: snaps, grid and ruler bar.
    const val SNAP_TO_RULER = "view.snapToRuler"
    const val SNAP_TO_SPECIAL_RULER = "view.snapToSpecialRuler"
    const val SNAP_TO_GRID = "view.snapToGrid"
    const val SHOW_GRID = "view.grid"
    const val RULER_BAR = "view.rulerBar"
    const val GRID_SETTINGS = "view.gridSettings"
    const val FIT_TO_NAVIGATOR = "view.fitToNavigator"
    const val PRINT_SIZE = "view.printSize"
    const val ZOOM_200 = "view.zoom200"
    const val RESET_DISPLAY = "view.resetDisplay"
    const val SCROLL_BAR = "view.scrollBar"
    const val SHOW_VECTOR_PATHS = "view.vectorPaths"
    const val SHOW_TONE_AREA = "view.toneArea"
    const val SHOW_PLAYBACK_FPS = "view.playbackFps"
    const val SHOW_ON_SCREEN_AREA = "view.onScreenArea"
    const val SHOW_TRANSPARENT_AREA = "view.transparentArea"
    const val SAFETY_MARGIN = "view.safetyMargin"
    const val SHOW_PAPER = "view.paper"
    /** The canvas in greys, by perceived lightness or by luminance. */
    const val GREY_PREVIEW = "view.greyPreview"
    const val GREY_BY_LUMINANCE = "view.greyByLuminance"
    const val TRANSFORM_LAUNCHER = "view.transformLauncher"
    const val OBJECT_LAUNCHER = "view.objectLauncher"
    const val TEXT_LAUNCHER = "view.textLauncher"
    const val EDITING_CEL_ONLY = "animation.editingCelOnly"
    const val CAMERA_FRAME = "animation.cameraFrame"
    const val ON_SCREEN_AREA_SETTINGS = "view.onScreenAreaSettings"
    // Select, Edit and View menu selection commands (their own block; selectionCommands lists them).
    const val SHRINK_SELECTION = "selection.shrink"
    const val EXPAND_SELECTION_1 = "selection.expand1"
    const val SHRINK_SELECTION_1 = "selection.shrink1"
    const val COPY_SELECTED_PIXELS = "edit.copySelectedPixels"
    const val PASTE_KEEPING_SELECTION = "edit.pasteKeepingSelection"
    const val SELECT_OVERLAPPING_VECTORS = "selection.overlappingVectors"
    const val SELECT_VECTORS_IN_AREA = "selection.vectorsInArea"
    const val SELECTION_BORDER = "view.selectionBorder"
    const val SELECTION_LAUNCHER = "view.selectionLauncher"
    const val ADVANCED_FILL = "edit.advancedFill"
    // View menu comic page marks and border snapping (their own block; comicViewCommands lists them).
    const val CROP_MARKS = "view.cropMarks"
    const val CROP_MARK_SETTINGS = "view.cropMarkSettings"
    const val SNAP_TO_BORDERS = "view.snapToBorders"
    const val SHOW_SNAP_GUIDES = "view.showSnapGuides"
    const val SNAP_BETWEEN_OBJECTS = "view.snapBetweenObjects"
    const val SNAP_BETWEEN_POINTS = "view.snapBetweenControlPoints"
    const val SNAP_ONLY_FRAME_BORDER = "view.snapOnlyFrameBorder"
    // File > Save as and Save duplicate (their own block; fileCommands lists them).
    const val SAVE_AS = "file.saveAs"
    const val SAVE_DUPLICATE = "file.saveDuplicate"
    const val REVERT = "file.revert"
    const val IMPORT_SVG = "file.importSvg"
    const val EXPORT_SVG = "file.exportSvg"
    const val MODIFIER_KEY_SETTINGS = "file.modifierKeySettings"
    const val RELOAD_WORKSPACE = "workspace.reload"
    const val WORKSPACE_IMPORT_SETTINGS = "workspace.importSettings"
    private const val POPUP_PREFIX = "popup."
    private const val MASK_PREFIX = "layer.mask."
    private const val CORRECTION_PREFIX = "layer.newCorrection."
    private const val RULER_PREFIX = "layer.ruler."
    private const val FRAME_PREFIX = "layer.frame."
    private const val BLEND_PREFIX = "layer.blend."
    private const val FILTER_PREFIX = "filter."
    private const val AUTO_PREFIX = "auto."

    fun filterId(kind: Int): String = "$FILTER_PREFIX$kind"
    /** The Edit > Tonal correction command of [kind]. */
    fun tonalId(kind: LayerAdjustmentKind): String = filterId(RasterFilterPreset.presetKind(kind))
    fun popupId(panel: EditorPanel): String = "$POPUP_PREFIX${panel.name}"
    fun popupPanel(id: String): EditorPanel? =
        id.takeIf { it.startsWith(POPUP_PREFIX) }?.let { name -> EditorPanel.entries.firstOrNull { it.name == name.removePrefix(POPUP_PREFIX) } }
    fun maskId(command: LayerMaskCommand): String = "$MASK_PREFIX${command.name}"
    /** Layer > New correction layer > [kind]. */
    fun correctionLayerId(kind: LayerAdjustmentKind): String = "$CORRECTION_PREFIX${kind.name}"
    fun correctionKind(id: String): LayerAdjustmentKind? =
        id.takeIf { it.startsWith(CORRECTION_PREFIX) }?.let { name -> LayerAdjustmentKind.entries.firstOrNull { it.name == name.removePrefix(CORRECTION_PREFIX) } }
    /** Layer > Ruler/Frame items, by the name of the editor's ruler or frame action. */
    fun rulerId(action: String): String = "$RULER_PREFIX$action"
    fun frameId(action: String): String = "$FRAME_PREFIX$action"
    fun rulerAction(id: String): String? = id.takeIf { it.startsWith(RULER_PREFIX) }?.removePrefix(RULER_PREFIX)
    fun frameAction(id: String): String? = id.takeIf { it.startsWith(FRAME_PREFIX) }?.removePrefix(FRAME_PREFIX)
    fun blendId(mode: LayerBlendMode): String = "$BLEND_PREFIX${mode.name}"
    fun maskCommand(id: String): LayerMaskCommand? =
        id.takeIf { it.startsWith(MASK_PREFIX) }?.let { name -> LayerMaskCommand.entries.firstOrNull { it.name == name.removePrefix(MASK_PREFIX) } }
    fun blendMode(id: String): LayerBlendMode? =
        id.takeIf { it.startsWith(BLEND_PREFIX) }?.let { name -> LayerBlendMode.entries.firstOrNull { it.name == name.removePrefix(BLEND_PREFIX) } }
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
        CommandSpec(CANVAS_SIZE, ShortcutCategory.CANVAS, "Canvas properties", "画布属性"),
        CommandSpec(CANVAS_FRAME, ShortcutCategory.CANVAS, "Resize canvas by dragging", "拖动改画布大小"),
        CommandSpec(INFINITE_CANVAS, ShortcutCategory.CANVAS, "Infinite canvas", "无限画布"),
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

    /** One per filter kind; Convert layer is the Layer > Convert layer, so it is a layer command. */
    val filterCommands: List<CommandSpec> = (0..RasterFilterPreset.LAST_KIND).map {
        CommandSpec(filterId(it), if (it == RasterFilterPreset.CONVERT_LAYER_KIND) ShortcutCategory.LAYERS else ShortcutCategory.FILTERS, filterKind = it)
    }

    /**
     * Layer, Select, Edit and View menu commands and tool keys that the palettes' buttons
     * already run; the editor runs each through the same code as its button.
     */
    val editorCommands: List<CommandSpec> = listOf(
        CommandSpec(AUTO_SELECT_TOOL, ShortcutCategory.TOOLS, "Auto select", "自动选择"),
        CommandSpec(OBJECT_TOOL, ShortcutCategory.TOOLS, "Object", "对象"),
        CommandSpec(FILL_OR_GRADIENT_TOOL, ShortcutCategory.TOOLS, "Fill / Gradient", "填充／渐变"),
        CommandSpec(CORRECT_LINE_TOOL, ShortcutCategory.TOOLS, "Correct line", "线修正"),
        CommandSpec(MOVE_LAYER_TOOL, ShortcutCategory.TOOLS, "Move layer", "移动图层"),
        CommandSpec(SELECT_LAYER_TOOL, ShortcutCategory.TOOLS, "Select layer", "选择图层"),
        CommandSpec(FIGURE_CYCLE_TOOL, ShortcutCategory.TOOLS, "Figure / Frame border / Ruler", "图形／分格边框／尺子"),
        CommandSpec(BRUSH_CYCLE_TOOL, ShortcutCategory.TOOLS, "Brush / Airbrush / Decoration", "毛笔／喷枪／装饰"),
        CommandSpec(REFER_MULTIPLE, ShortcutCategory.EDITING, "Refer multiple", "多图层参照"),
        CommandSpec(LAYER_COLOR, ShortcutCategory.LAYERS, "Layer color", "图层颜色"),
        CommandSpec(TRANSPARENT_COLOR, ShortcutCategory.EDITING, "Transparent color", "透明色"),
        CommandSpec(RESELECT, ShortcutCategory.EDITING, "Reselect", "重新选择"),
        CommandSpec(EXPAND_SELECTION, ShortcutCategory.EDITING, "Expand selected area", "扩大选择范围"),
        CommandSpec(FEATHER_SELECTION, ShortcutCategory.EDITING, "Feather selection", "羽化选区"),
        CommandSpec(COLOR_RANGE, ShortcutCategory.EDITING, "Select color gamut", "色域选择"),
        CommandSpec(QUICK_MASK, ShortcutCategory.EDITING, "Quick mask", "快速蒙版"),
        CommandSpec(CLEAR_OUTSIDE, ShortcutCategory.EDITING, "Clear outside selection", "删除选区外内容"),
        CommandSpec(FREE_TRANSFORM, ShortcutCategory.EDITING, "Free transform", "自由变换"),
        CommandSpec(ROTATE_CANVAS_CLOCKWISE, ShortcutCategory.CANVAS, "Rotate canvas 90° clockwise", "画布顺时针旋转 90°"),
        CommandSpec(ROTATE_CANVAS_COUNTERCLOCKWISE, ShortcutCategory.CANVAS, "Rotate canvas 90° counterclockwise", "画布逆时针旋转 90°"),
        CommandSpec(ROTATE_CANVAS_180, ShortcutCategory.CANVAS, "Rotate canvas 180°", "画布旋转 180°"),
        CommandSpec(CLIP_LAYER, ShortcutCategory.LAYERS, "Clip to layer below", "剪贴到下方图层"),
        CommandSpec(LOCK_LAYER, ShortcutCategory.LAYERS, "Lock layer", "锁定图层"),
        CommandSpec(LOCK_TRANSPARENT, ShortcutCategory.LAYERS, "Lock transparent pixels", "锁定透明像素"),
        CommandSpec(REFERENCE_LAYER, ShortcutCategory.LAYERS, "Set as reference layer", "设为参照图层"),
        CommandSpec(DRAFT_LAYER, ShortcutCategory.LAYERS, "Set as draft layer", "设为草稿图层"),
        CommandSpec(GROUP_LAYERS, ShortcutCategory.LAYERS, "Create folder and insert layer", "创建文件夹并插入图层"),
        CommandSpec(UNGROUP_LAYERS, ShortcutCategory.LAYERS, "Ungroup layer folder", "解除图层文件夹"),
        CommandSpec(DUPLICATE_LAYER, ShortcutCategory.LAYERS, "Duplicate layer", "复制图层"),
        CommandSpec(DELETE_LAYER, ShortcutCategory.LAYERS, "Delete layer", "删除图层"),
        CommandSpec(MERGE_SELECTED, ShortcutCategory.LAYERS, "Merge selected layers", "合并所选图层"),
        CommandSpec(MERGE_VISIBLE, ShortcutCategory.LAYERS, "Merge visible layers", "合并可见图层"),
        CommandSpec(MERGE_VISIBLE_COPY, ShortcutCategory.LAYERS, "Merge visible to new layer", "合并可见图层副本"),
        CommandSpec(FLATTEN, ShortcutCategory.LAYERS, "Flatten image", "平面化图像"),
        CommandSpec(TRANSFER_TO_LOWER, ShortcutCategory.LAYERS, "Transfer to lower layer", "转移到下一图层"),
        CommandSpec(SELECTION_FROM_LAYER, ShortcutCategory.LAYERS, "Selection from layer", "根据图层创建选区"),
        CommandSpec(NEW_VECTOR_LAYER, ShortcutCategory.LAYERS, "New vector layer", "新建矢量图层"),
        CommandSpec(NEW_GRADIENT_LAYER, ShortcutCategory.LAYERS, "New gradient layer", "新建渐变图层"),
        CommandSpec(NEW_FILL_LAYER, ShortcutCategory.LAYERS, "New fill layer", "新建填充图层"),
        CommandSpec(NEW_TONE_LAYER, ShortcutCategory.LAYERS, "New tone layer", "新建网点图层"),
        CommandSpec(NEW_PAPER_LAYER, ShortcutCategory.LAYERS, "New paper layer", "新建纸张图层"),
        CommandSpec(RASTERIZE, ShortcutCategory.LAYERS, "Rasterize", "栅格化"),
        CommandSpec(SHOW_LAYER, ShortcutCategory.LAYERS, "Show layer", "显示图层"),
        CommandSpec(LAYER_OPACITY_DOWN, ShortcutCategory.LAYERS, "Layer opacity −10%", "图层不透明度 −10%"),
        CommandSpec(LAYER_OPACITY_UP, ShortcutCategory.LAYERS, "Layer opacity +10%", "图层不透明度 +10%"),
        CommandSpec(BRUSH_DENSITY_DOWN, ShortcutCategory.BRUSH_ADJUSTMENTS, "Reduce brush density", "降低笔刷浓度"),
        CommandSpec(BRUSH_DENSITY_UP, ShortcutCategory.BRUSH_ADJUSTMENTS, "Increase brush density", "提高笔刷浓度"),
        CommandSpec(TOGGLE_SPECIAL_RULER_SNAP, ShortcutCategory.CANVAS, "Toggle special ruler snapping", "切换特殊尺规吸附"),
        CommandSpec(PARTICLE_DENSITY_DOWN, ShortcutCategory.BRUSH_ADJUSTMENTS, "Reduce particle density", "降低粒子密度"),
        CommandSpec(PARTICLE_DENSITY_UP, ShortcutCategory.BRUSH_ADJUSTMENTS, "Increase particle density", "提高粒子密度"),
    )

    /** Layer > Ruler/Frame items: the editor's ruler and frame action names with their own names. */
    val rulerFrameCommands: List<CommandSpec> = listOf(
        CommandSpec(rulerId("TOGGLE_SHOW"), ShortcutCategory.LAYERS, "Show ruler", "显示尺规"),
        CommandSpec(rulerId("RANGE_EDITING_TARGET"), ShortcutCategory.LAYERS, "Ruler: show only when editing target", "尺规：仅在编辑对象时显示"),
        CommandSpec(rulerId("RANGE_SAME_FOLDER"), ShortcutCategory.LAYERS, "Ruler: show in same folder", "尺规：在同一文件夹中显示"),
        CommandSpec(rulerId("RANGE_ALL_LAYERS"), ShortcutCategory.LAYERS, "Ruler: show in all layers", "尺规：在所有图层中显示"),
        CommandSpec(rulerId("TOGGLE_LINK_LAYER"), ShortcutCategory.LAYERS, "Link ruler to layer", "尺规链接到图层"),
        CommandSpec(rulerId("TOGGLE_LINK_GUIDES"), ShortcutCategory.LAYERS, "Link guides to ruler", "参考线链接到尺规"),
        CommandSpec(rulerId("SELECTION"), ShortcutCategory.LAYERS, "Selection from ruler", "从尺规创建选区"),
        CommandSpec(rulerId("DRAW_ALONG"), ShortcutCategory.LAYERS, "Draw along ruler", "沿尺规描绘"),
        CommandSpec(rulerId("FROM_VECTOR"), ShortcutCategory.LAYERS, "Ruler from vector", "从矢量创建尺规"),
        CommandSpec(rulerId("CREATE_PERSPECTIVE"), ShortcutCategory.LAYERS, "Create perspective ruler", "创建透视尺规"),
        CommandSpec(rulerId("PERSPECTIVE_SETTINGS"), ShortcutCategory.LAYERS, "Perspective ruler settings", "透视尺规设置"),
        CommandSpec(rulerId("SPECIAL_SETTINGS"), ShortcutCategory.LAYERS, "Special ruler settings", "特殊尺规设置"),
        CommandSpec(rulerId("DELETE"), ShortcutCategory.LAYERS, "Delete ruler", "删除尺规"),
        CommandSpec(frameId("CREATE"), ShortcutCategory.LAYERS, "New frame border folder", "新建分格文件夹"),
        CommandSpec(frameId("DIVIDE_EQUALLY"), ShortcutCategory.LAYERS, "Divide frame border equally", "等分分格"),
        CommandSpec(frameId("COMBINE"), ShortcutCategory.LAYERS, "Combine selected frames", "合并所选分格"),
        CommandSpec(frameId("DELETE_SELECTED"), ShortcutCategory.LAYERS, "Delete selected frames", "删除所选分格"),
        CommandSpec(frameId("SETTINGS"), ShortcutCategory.LAYERS, "Frame border settings", "分格框线设置"),
        CommandSpec(frameId("REMOVE_BORDER"), ShortcutCategory.LAYERS, "Delete frame border", "删除分格框线"),
        CommandSpec(frameId("TOGGLE_OUTSIDE"), ShortcutCategory.LAYERS, "Show outside frame", "显示到分格外"),
    )

    /** Animation menu: playback, frame moves and Edit track's renames. They have no default keys. */
    val animationCommands: List<CommandSpec> = listOf(
        CommandSpec(ANIMATION_PLAY_STOP, ShortcutCategory.ANIMATION, "Play/Stop", "播放/停止"),
        CommandSpec(ANIMATION_GO_TO_START, ShortcutCategory.ANIMATION, "Go to start", "移到开头"),
        CommandSpec(ANIMATION_GO_TO_END, ShortcutCategory.ANIMATION, "Go to end", "移到末尾"),
        CommandSpec(ANIMATION_PREVIOUS_FRAME, ShortcutCategory.ANIMATION, "Go to previous frame", "移到上一帧"),
        CommandSpec(ANIMATION_NEXT_FRAME, ShortcutCategory.ANIMATION, "Go to next frame", "移到下一帧"),
        CommandSpec(ANIMATION_LOOP_PLAY, ShortcutCategory.ANIMATION, "Loop play", "循环播放"),
        CommandSpec(ANIMATION_RENAME_TIMELINE_ORDER, ShortcutCategory.ANIMATION, "Rename in timeline order", "按时间轴顺序重命名"),
        CommandSpec(ANIMATION_RENAME_LAYER_ORDER, ShortcutCategory.ANIMATION, "Rename in layer order", "按图层顺序重命名"),
        CommandSpec(ANIMATION_ONION_SKIN, ShortcutCategory.ANIMATION, "Enable onion skin", "启用洋葱皮"),
        CommandSpec(ANIMATION_LIGHT_TABLE, ShortcutCategory.ANIMATION, "Enable light table", "启用透写台"),
        CommandSpec(ANIMATION_LIGHT_TABLE_REGISTER, ShortcutCategory.ANIMATION, "Register selected layer", "登记所选图层"),
        CommandSpec(ANIMATION_LIGHT_TABLE_CLEAR, ShortcutCategory.ANIMATION, "Deregister all images from light table", "从透写台取消登记所有图像"),
        CommandSpec(ANIMATION_CHECK_CEL_MOTION, ShortcutCategory.ANIMATION, "Check cel motion by key input", "通过按键确认赛璐动作"),
        CommandSpec(ANIMATION_LIGHT_TABLE_TOOL, ShortcutCategory.ANIMATION, "Enable/disable light table tool", "启用/禁用透写台工具"),
        CommandSpec(ANIMATION_EDIT_TIMELINE_TOOL, ShortcutCategory.ANIMATION, "Edit timeline tool", "编辑时间轴工具"),
        CommandSpec(ANIMATION_LOCK_CEL, ShortcutCategory.ANIMATION, "Lock current animation cel as editing target", "将当前动画赛璐锁定为编辑对象"),
        CommandSpec(ANIMATION_REGISTER_ONION, ShortcutCategory.ANIMATION, "Register onion skin images", "登记洋葱皮图像"),
        CommandSpec(ANIMATION_ENABLE_KEYFRAMES, ShortcutCategory.ANIMATION, "Enable keyframes on this layer", "在此图层启用关键帧"),
        CommandSpec(ANIMATION_ADD_KEYFRAME, ShortcutCategory.ANIMATION, "Add keyframe", "添加关键帧"),
        CommandSpec(ANIMATION_DELETE_KEYFRAME, ShortcutCategory.ANIMATION, "Delete keyframe", "删除关键帧"),
        CommandSpec(ANIMATION_KEY_HOLD, ShortcutCategory.ANIMATION, "Switch keyframe to hold interpolation", "将关键帧切换为保持插值"),
        CommandSpec(ANIMATION_KEY_LINEAR, ShortcutCategory.ANIMATION, "Switch keyframe to linear interpolation", "将关键帧切换为线性插值"),
        CommandSpec(ANIMATION_KEY_SMOOTH, ShortcutCategory.ANIMATION, "Switch keyframe to smooth interpolation", "将关键帧切换为平滑插值"),
        CommandSpec(ANIMATION_PREVIOUS_KEYFRAME, ShortcutCategory.ANIMATION, "Previous keyframe", "上一个关键帧"),
        CommandSpec(ANIMATION_NEXT_KEYFRAME, ShortcutCategory.ANIMATION, "Next keyframe", "下一个关键帧"),
        CommandSpec(ANIMATION_GO_TO_FRAME, ShortcutCategory.ANIMATION, "Go to specified frame", "转到指定帧"),
        CommandSpec(ANIMATION_EDIT_KEYED_LAYER, ShortcutCategory.ANIMATION, "Edit layers with active keyframes", "编辑启用了关键帧的图层"),
    ) + AnimationMenuCatalog.commands

    /** One command per correction layer kind; the editor names them. */
    val correctionCommands: List<CommandSpec> = LayerAdjustmentKind.entries.map { CommandSpec(correctionLayerId(it), ShortcutCategory.LAYERS) }

    /** One command per layer mask command and per blending mode; the editor names them. */
    val maskCommands: List<CommandSpec> = LayerMaskCommand.entries.filter { it != LayerMaskCommand.REPLACE_SURFACE }
        .map { CommandSpec(maskId(it), ShortcutCategory.LAYERS) }
    val blendCommands: List<CommandSpec> = LayerBlendMode.entries.map { CommandSpec(blendId(it), ShortcutCategory.LAYERS) }

    /** The pop-up palettes: one command per palette, shown at the pen until a tap outside. The editor names them. */
    val popupCommands: List<CommandSpec> = EditorPanel.entries.map { CommandSpec(popupId(it), ShortcutCategory.POPUP_PALETTES) }

    val workspaceCommands: List<CommandSpec> = listOf(
        CommandSpec(RELOAD_WORKSPACE, ShortcutCategory.PANELS, "Reload workspace", "重新载入工作区"),
        CommandSpec(WORKSPACE_IMPORT_SETTINGS, ShortcutCategory.PANELS, "Workspace import settings", "工作区导入设置"),
    )

    /** View menu snap, grid and ruler bar commands; [app.inkloom.ui.viewSnapCommands] runs them. */
    val viewCommands: List<CommandSpec> = listOf(
        CommandSpec(SNAP_TO_RULER, ShortcutCategory.CANVAS, "Snap to ruler", "吸附到尺规"),
        CommandSpec(SNAP_TO_SPECIAL_RULER, ShortcutCategory.CANVAS, "Snap to special ruler", "吸附到特殊尺规"),
        CommandSpec(SNAP_TO_GRID, ShortcutCategory.CANVAS, "Snap to grid", "吸附到网格"),
        CommandSpec(SHOW_SNAP_GUIDES, ShortcutCategory.CANVAS, "Show guides when snapping", "吸附时显示参考线"),
        CommandSpec(SNAP_BETWEEN_OBJECTS, ShortcutCategory.CANVAS, "Snap between objects", "吸附到对象之间"),
        CommandSpec(SNAP_BETWEEN_POINTS, ShortcutCategory.CANVAS, "Snap between control points", "吸附到控制点之间"),
        CommandSpec(SHOW_GRID, ShortcutCategory.CANVAS, "Grid", "网格"),
        CommandSpec(RULER_BAR, ShortcutCategory.CANVAS, "Ruler bar", "标尺栏"),
        CommandSpec(GRID_SETTINGS, ShortcutCategory.CANVAS, "Grid/Ruler bar settings", "网格/标尺栏设置"),
        CommandSpec(FIT_TO_NAVIGATOR, ShortcutCategory.CANVAS, "Fit to navigator", "适应导航器"),
        CommandSpec(PRINT_SIZE, ShortcutCategory.CANVAS, "Print size", "打印尺寸"),
        CommandSpec(ZOOM_200, ShortcutCategory.CANVAS, "200%", "200%"),
        CommandSpec(RESET_DISPLAY, ShortcutCategory.CANVAS, "Reset display", "重置显示"),
        CommandSpec(SCROLL_BAR, ShortcutCategory.CANVAS, "Scroll bar", "滚动条"),
        CommandSpec(SHOW_VECTOR_PATHS, ShortcutCategory.CANVAS, "Show vector path", "显示矢量路径"),
        CommandSpec(SHOW_TONE_AREA, ShortcutCategory.CANVAS, "Show tone area", "显示网点区域"),
        CommandSpec(SHOW_PLAYBACK_FPS, ShortcutCategory.CANVAS, "Show playback fps", "显示播放帧率"),
        CommandSpec(SHOW_ON_SCREEN_AREA, ShortcutCategory.CANVAS, "Show on-screen area", "显示屏幕显示范围"),
        CommandSpec(SHOW_TRANSPARENT_AREA, ShortcutCategory.CANVAS, "Transparent area", "透明部分"),
        CommandSpec(SHOW_PAPER, ShortcutCategory.CANVAS, "Paper", "纸张"),
        CommandSpec(GREY_PREVIEW, ShortcutCategory.CANVAS, "Greyscale preview", "灰度预览"),
        CommandSpec(GREY_BY_LUMINANCE, ShortcutCategory.CANVAS, "Greyscale by luminance", "灰度按亮度计算"),
        CommandSpec(TRANSFORM_LAUNCHER, ShortcutCategory.CANVAS, "Transform launcher", "变形启动器"),
        CommandSpec(TEXT_LAUNCHER, ShortcutCategory.CANVAS, "Text launcher", "文字启动器"),
        CommandSpec(OBJECT_LAUNCHER, ShortcutCategory.CANVAS, "Object launcher", "对象启动器"),
        CommandSpec(EDITING_CEL_ONLY, ShortcutCategory.ANIMATION, "Show editing cel only", "仅显示编辑中的赛璐"),
        CommandSpec(CAMERA_FRAME, ShortcutCategory.ANIMATION, "Show 2D camera frame", "显示 2D 摄像机框"),
        CommandSpec(ON_SCREEN_AREA_SETTINGS, ShortcutCategory.CANVAS, "On-screen area settings", "屏幕显示范围设置"),
    )

    /** The selection commands of the Select, Edit and View menus; [app.inkloom.ui.selectionCommands] runs them. */
    val selectionCommands: List<CommandSpec> = listOf(
        CommandSpec(SHRINK_SELECTION, ShortcutCategory.EDITING, "Shrink selected area", "缩小选择范围"),
        CommandSpec(EXPAND_SELECTION_1, ShortcutCategory.EDITING, "Expand selection by 1 pixel", "选区扩大 1 像素"),
        CommandSpec(SHRINK_SELECTION_1, ShortcutCategory.EDITING, "Shrink selection by 1 pixel", "选区缩小 1 像素"),
        CommandSpec(COPY_SELECTED_PIXELS, ShortcutCategory.EDITING, "Copy selected area", "拷贝选区"),
        CommandSpec(PASTE_KEEPING_SELECTION, ShortcutCategory.EDITING, "Paste without deselecting", "粘贴（不取消选区）"),
        CommandSpec(SELECT_OVERLAPPING_VECTORS, ShortcutCategory.EDITING, "Select overlapping vectors", "选择重叠的矢量"),
        CommandSpec(SELECT_VECTORS_IN_AREA, ShortcutCategory.EDITING, "Select vectors within area", "选择范围内的矢量"),
        CommandSpec(ADVANCED_FILL, ShortcutCategory.EDITING, "Advanced fill", "高级填充"),
        CommandSpec(SELECTION_BORDER, ShortcutCategory.CANVAS, "Selection border", "选择范围边界线"),
        CommandSpec(SELECTION_LAUNCHER, ShortcutCategory.CANVAS, "Selection launcher", "选择范围启动器"),
        CommandSpec(TO_SELECTION_LAYER, ShortcutCategory.LAYERS, "Convert to selection layer", "转换为选区图层"),
        CommandSpec(SELECTION_LAYER_TO_SELECTION, ShortcutCategory.LAYERS, "Convert selection layer to selection", "将选区图层转换为选区"),
    )

    /**
     * View menu items for comic page marks and snapping frames to the borders: one switch shows
     * the crop marks, bleed, inner border and safety margin together; [app.inkloom.ui.viewSnapCommands] runs them.
     */
    val comicViewCommands: List<CommandSpec> = listOf(
        CommandSpec(CROP_MARKS, ShortcutCategory.CANVAS, "Crop marks/Inner border", "裁切线/基本边框"),
        CommandSpec(CROP_MARK_SETTINGS, ShortcutCategory.CANVAS, "Crop marks/Inner border settings", "裁切线/基本边框设置"),
        CommandSpec(SAFETY_MARGIN, ShortcutCategory.CANVAS, "Safety margin", "安全线"),
        CommandSpec(SNAP_TO_BORDERS, ShortcutCategory.CANVAS, "Snap to canvas edge/inner border", "吸附到画布边缘/基本边框"),
        CommandSpec(SNAP_ONLY_FRAME_BORDER, ShortcutCategory.CANVAS, "Snap only to frame border's canvas/default border", "仅分格边框吸附到画布/基本边框"),
    )

    /** File > Save as and Save duplicate; [app.inkloom.ui.fileCommands] runs them. */
    val fileCommands: List<CommandSpec> = listOf(
        CommandSpec(SAVE_AS, ShortcutCategory.FILE, "Save as", "另存为"),
        CommandSpec(SAVE_DUPLICATE, ShortcutCategory.FILE, "Save duplicate", "保存副本"),
        CommandSpec(REVERT, ShortcutCategory.FILE, "Revert", "复原"),
        CommandSpec(IMPORT_SVG, ShortcutCategory.FILE, "Import vector (SVG)", "导入矢量 (SVG)"),
        CommandSpec(EXPORT_SVG, ShortcutCategory.FILE, "Export vector layer as SVG", "将矢量图层导出为 SVG"),
        CommandSpec(MODIFIER_KEY_SETTINGS, ShortcutCategory.FILE, "Modifier key settings", "修饰键设置"),
    )

    /** Every command the editor runs on its palettes' own handlers. */
    /** Window > Material items, each opening the Material palette at its category. */
    val materialCategoryCommands: List<CommandSpec> = app.inkloom.document.MaterialCategory.entries.map {
        CommandSpec(it.commandId, ShortcutCategory.PANELS, "Material [${it.path}]", "素材 [${it.zh}]")
    }

    val targetCommands: List<CommandSpec> = TransformModeCommands.specs + materialCategoryCommands + editorCommands + rulerFrameCommands + animationCommands + correctionCommands + maskCommands + blendCommands + popupCommands + workspaceCommands +
        FigureInputCommands.specs

    /** Every command, with one per auto action in [autoActions]. */
    private val fixed: List<CommandSpec> = shortcutCommands + menuCommands + filterCommands + targetCommands + viewCommands + selectionCommands + comicViewCommands + fileCommands + ExtraCommandCatalog.commands + AlignCommandCatalog.commands + FilesPrintCommands.specs + MediaCommands.specs
    private val fixedById: Map<String, CommandSpec> = fixed.associateBy(CommandSpec::id)

    private fun autoActionSpec(action: AutoAction) =
        CommandSpec(autoActionCommandId(action.id), ShortcutCategory.AUTO_ACTIONS, action.name, action.name, autoActionId = action.id)

    fun all(autoActions: List<AutoAction> = emptyList()): List<CommandSpec> = fixed + autoActions.map(::autoActionSpec)

    fun find(id: String, autoActions: List<AutoAction> = emptyList()): CommandSpec? =
        fixedById[id] ?: fixedById[app.inkloom.document.LegacyKeys.command(id)] ?: autoActions.firstOrNull { autoActionCommandId(it.id) == id }?.let(::autoActionSpec)
}
