package app.inkloom.ui

import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.color.TransparentInk
import app.inkloom.document.CanvasOrientationChange
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerReferenceFlag
import app.inkloom.document.LayerRole
import app.inkloom.document.LayerTreeAction
import app.inkloom.document.RasterLayerMergeOperation
import app.inkloom.document.RasterLayerMergeRequest
import app.inkloom.document.canClipToBelow
import app.inkloom.engine.v5.surface.MaskComposeMode
import app.inkloom.engine.v5.tools.SelectionTransformMode
import app.inkloom.model.EditorTool
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ViewToolKind
import app.inkloom.settings.WorkspaceCarry

/**
 * Where the palettes' own code says which command it just did, so an auto action being recorded
 * gets the step whichever button, key or command did it. The editor on screen listens. It is not
 * a field of the editors that report, so Compose's view of them stays as it was.
 */
internal object PerformedCommands {
    var report: (String) -> Unit = {}
}

/** A popup of the selection launcher that a command asks for; the launcher opens it and clears the request. */
internal enum class SelectionLauncherPopup { MODIFY, FEATHER }

internal object SelectionLauncherRequests {
    var pending by mutableStateOf<SelectionLauncherPopup?>(null)
    /** The feather pop-up is open: the launcher stays up for it even when View > Selection launcher is off. */
    var featherOpen by mutableStateOf(false)

    /** Select > Feather shows the launcher's feather pop-up whether or not the launcher is shown. */
    val needsLauncher: Boolean get() = pending == SelectionLauncherPopup.FEATHER || featherOpen

    fun take(): SelectionLauncherPopup? = pending.also { pending = null }
}

/**
 * The editor's layer, selection, colour and tool-key commands, each on the code its palette
 * button already calls: the canvas, the layer appearance and mask editors, and the few editor
 * callbacks that keep state. Built once per composition; it also tells [host] when the editor is
 * settled and takes the palettes' reports of what their buttons did, so they can be recorded.
 */
internal class EditorCommandWiring(
    host: EditorCommandHost,
    private val canvas: () -> InkCanvasView?,
    private val page: () -> InkPage,
    private val activeLayerId: () -> String,
    private val selectedLayers: () -> Set<String>,
    private val appearance: LayerAppearanceEditor,
    private val masks: LayerMaskEditor,
    private val toggleLock: (String) -> Unit,
    private val toggleAlphaLock: (String) -> Unit,
    private val selectLayerContents: (String, MaskComposeMode) -> Unit,
    private val chooseSelectionShape: (SelectionShape) -> Unit,
    private val quickMask: () -> Unit,
    private val transparentColor: () -> Unit,
    private val orientCanvas: (CanvasOrientationChange) -> Unit,
    private val bridge: EditorBridge? = null,
    private val currentColor: () -> Int = { 0 },
    setColor: (Int) -> Unit = {},
    brushes: () -> List<app.inkloom.model.ImportedBrush> = { emptyList() },
    selectBrush: (app.inkloom.model.ImportedBrush) -> Unit = {},
    /** The layers a drag on the canvas picked, topmost first. */
    pickLayers: (List<String>) -> Unit = {},
    private val toggleLayerPick: () -> Unit = {},
    private val currentBrushKind: () -> BrushToolKind? = { null },
    private val pickBrushKind: (BrushToolKind) -> Unit = {},
    /** The editor's palettes, for the pop-up palettes at the pen and reloading the workspace. */
    private val panels: EditorPanelState? = null,
    private val activeBrush: () -> app.inkloom.model.ImportedBrush? = { null },
    /** Saves an edit of the active brush as its Tool property bars do. */
    private val saveBrushInPlace: (app.inkloom.model.ImportedBrush, app.inkloom.brushpresetv5.BrushPresetV5) -> Unit = { _, _ -> },
    /** The Layer menu items the layer palette's menus run; the palette finds them on [host]. */
    private val layerMenu: LayerMenuActions = LayerMenuActions.NONE,
    private val toggleVisibility: (String) -> Unit = {},
    /** CSP's Animation menu: playback and frame moves on the animation folder being drawn in. */
    private val animation: AnimationCommands = AnimationCommands.NONE,
) : EditorCommandTarget {
    init {
        canvas()?.let { view ->
            view.onLayersPicked = pickLayers
            view.onSelectionBrushSizeAdjusted = { size -> bridge?.changeSettings { it.copy(selectionBrushSize = size) } }
        }
        PerformedCommands.report = host::performed
        host.settled = ::settled
        // A recorded filter step replays as the dialog's Apply does, on the current layers.
        host.applyFilter = { preset ->
            canvas()?.let { view -> view.onRasterFilterPreviewRequested(preset.effect()); view.onRasterFilterFinished(true); true } ?: false
        }
        // The palettes that run commands (Quick Access) find the host on the bridge, with the drawing colour and brushes.
        host.currentColor = currentColor
        host.setColor = setColor
        host.brushes = brushes
        host.selectBrush = selectBrush
        bridge?.commandHost = host
        host.layerMenu = layerMenu
        host.animation = animation
    }

    private val animationIds = CommandCatalog.animationCommands.mapTo(hashSetOf()) { it.id }

    private fun layer(): InkLayer? = activeLayerId().let { id -> page().layers.firstOrNull { it.id == id } }

    /** Nothing is being published and the page shows the current layer, so the next step acts on what the last one left. */
    private fun settled(): Boolean = canvas()?.selectionLayerTransferPending != true && layer() != null

    override fun run(id: String, editor: EditorCommandHandlers) {
        val layerId = activeLayerId()
        val view = canvas()
        when (id) {
            CommandCatalog.CLIP_LAYER -> appearance.toggleClipping(layerId)
            CommandCatalog.LOCK_LAYER -> toggleLock(layerId)
            CommandCatalog.LOCK_TRANSPARENT -> toggleAlphaLock(layerId)
            CommandCatalog.REFERENCE_LAYER -> appearance.toggleReferenceFlag(layerId, LayerReferenceFlag.REFERENCE)
            CommandCatalog.DRAFT_LAYER -> appearance.toggleReferenceFlag(layerId, LayerReferenceFlag.DRAFT)
            CommandCatalog.GROUP_LAYERS -> view?.requestLayerTree(LayerTreeAction.GROUP_SELECTED, layerId, selectedLayers() + layerId)
            CommandCatalog.UNGROUP_LAYERS -> view?.requestLayerTree(LayerTreeAction.UNGROUP, layerId)
            CommandCatalog.DUPLICATE_LAYER -> view?.requestLayerTree(LayerTreeAction.DUPLICATE, layerId)
            CommandCatalog.DELETE_LAYER -> view?.requestLayerTree(LayerTreeAction.DELETE, layerId)
            CommandCatalog.MERGE_SELECTED -> merge(RasterLayerMergeOperation.MERGE_SELECTED)
            CommandCatalog.MERGE_VISIBLE -> merge(RasterLayerMergeOperation.MERGE_VISIBLE)
            CommandCatalog.MERGE_VISIBLE_COPY -> merge(RasterLayerMergeOperation.MERGE_VISIBLE_COPY)
            CommandCatalog.FLATTEN -> merge(RasterLayerMergeOperation.FLATTEN)
            CommandCatalog.TRANSFER_TO_LOWER -> merge(RasterLayerMergeOperation.TRANSFER_TO_LOWER)
            CommandCatalog.SELECTION_FROM_LAYER -> selectLayerContents(layerId, MaskComposeMode.REPLACE)
            CommandCatalog.LAYER_OPACITY_DOWN -> stepOpacity(-OPACITY_STEP)
            CommandCatalog.LAYER_OPACITY_UP -> stepOpacity(OPACITY_STEP)
            CommandCatalog.RESELECT -> { selectionTool(editor); view?.reselect() }
            CommandCatalog.EXPAND_SELECTION -> editor.selection?.let { openSelectionDialog(it) { SelectionDialogState.modify = SelectionModify.EXPAND } }
            CommandCatalog.FEATHER_SELECTION -> SelectionLauncherRequests.pending = SelectionLauncherPopup.FEATHER
            CommandCatalog.COLOR_RANGE -> SelectionDialogState.colorGamut = true
            CommandCatalog.QUICK_MASK -> quickMask()
            CommandCatalog.CLEAR_OUTSIDE -> view?.deleteOutsideSelection()
            CommandCatalog.FREE_TRANSFORM -> if (view?.enterFreeTransform() == true) view.setSelectionTransformMode(SelectionTransformMode.DISTORT)
            CommandCatalog.ROTATE_CANVAS_CLOCKWISE -> orientCanvas(CanvasOrientationChange.ROTATE_CLOCKWISE)
            CommandCatalog.ROTATE_CANVAS_COUNTERCLOCKWISE -> orientCanvas(CanvasOrientationChange.ROTATE_COUNTERCLOCKWISE)
            CommandCatalog.ROTATE_CANVAS_180 -> orientCanvas(CanvasOrientationChange.ROTATE_180)
            CommandCatalog.TRANSPARENT_COLOR -> transparentColor()
            CommandCatalog.AUTO_SELECT_TOOL -> { selectionTool(editor); chooseSelectionShape(SelectionShape.MAGIC_WAND) }
            CommandCatalog.OBJECT_TOOL -> { selectionTool(editor); chooseSelectionShape(SelectionShape.OBJECT) }
            CommandCatalog.FILL_OR_GRADIENT_TOOL -> editor.chooseTool(if (editor.tool() == EditorTool.FILL) EditorTool.GRADIENT else EditorTool.FILL)
            CommandCatalog.CORRECT_LINE_TOOL -> editor.chooseTool(EditorTool.CORRECT_LINE)
            CommandCatalog.MOVE_LAYER_TOOL -> ViewToolSelection.pick(ViewToolKind.MOVE_LAYER)
            CommandCatalog.SELECT_LAYER_TOOL -> toggleLayerPick()
            // CSP's U and B: the next tool of the key's group on each press.
            CommandCatalog.FIGURE_CYCLE_TOOL -> when (editor.tool()) {
                EditorTool.SHAPE -> editor.chooseTool(EditorTool.FRAME)
                EditorTool.FRAME -> editor.chooseTool(EditorTool.RULER)
                else -> editor.shortcut(app.inkloom.settings.ShortcutAction.SHAPE_TOOL)
            }
            CommandCatalog.BRUSH_CYCLE_TOOL -> pickBrushKind(when (currentBrushKind()) {
                BrushToolKind.BRUSH -> BrushToolKind.AIRBRUSH
                BrushToolKind.AIRBRUSH -> BrushToolKind.DECORATION
                else -> BrushToolKind.BRUSH
            })
            CommandCatalog.REFER_MULTIPLE -> bridge?.changeSettings { CanvasModifierMap.toggledReference(it, editor.tool()) }
            // CSP's "Switch using layer color": on with CSP's layer colour, as the Layer property button; selected layers follow.
            CommandCatalog.TOGGLE_SPECIAL_RULER_SNAP -> canvas()?.toggleSpecialRulerSnap()
            in app.inkloom.settings.FigureInputCommands.ids -> bridge?.changeSettings { app.inkloom.settings.FigureInputCommands.toggled(id, it, editor.tool()) ?: it }
            CommandCatalog.LAYER_COLOR -> layer()?.let { current ->
                appearance.setColorReplacement(current.id, if (current.colorReplacement != null) null else app.inkloom.document.DEFAULT_LAYER_COLOR)
            }
            in app.inkloom.brushpresetv5.BrushDensityCommands.ids -> densityStep(id)?.let { (brush, preset) -> saveBrushInPlace(brush, preset) }
            // CSP's Reload workspace: the workspace in use as saved, its tool rail with it.
            CommandCatalog.RELOAD_WORKSPACE -> panels?.reload()?.let { saved -> bridge?.changeSettings { WorkspaceCarry.apply(it, saved, shortcuts = false, commandBar = false) } }
            CommandCatalog.WORKSPACE_IMPORT_SETTINGS -> panels?.importSettingsOpen = true
            CommandCatalog.NEW_VECTOR_LAYER -> layerMenu.newVector()
            CommandCatalog.NEW_GRADIENT_LAYER, CommandCatalog.NEW_FILL_LAYER, CommandCatalog.NEW_TONE_LAYER, CommandCatalog.NEW_PAPER_LAYER ->
                LayerMenuActions.generatedKind(id)?.let(layerMenu::newGenerated)
            CommandCatalog.RASTERIZE -> layerMenu.rasterize(layerId)
            CommandCatalog.SHOW_LAYER -> toggleVisibility(layerId)
            in animationIds -> animation.run(id)
            else -> {
                // A pop-up palette opens at the pen, wherever it was last seen over the canvas.
                app.inkloom.settings.TransformModeCommands.mode(id)?.let { mode -> if (view?.enterFreeTransform() == true) view.setSelectionTransformMode(mode) }
                app.inkloom.document.MaterialCategory.ofCommand(id)?.let { category ->
                    MaterialPaletteFocus.requested = category; panels?.show(app.inkloom.settings.EditorPanel.MATERIALS, true); panels?.focus(app.inkloom.settings.EditorPanel.MATERIALS)
                }
                CommandCatalog.popupPanel(id)?.let { panel -> panels?.popUpAtPen(panel, view?.pointerInWindow()?.let { (x, y) -> androidx.compose.ui.geometry.Offset(x, y) }) }
                CommandCatalog.maskCommand(id)?.let { masks.execute(layerId, it) }
                CommandCatalog.blendMode(id)?.let { appearance.setBlendMode(layerId, it) }
                CommandCatalog.correctionKind(id)?.let(layerMenu::newCorrection)
                LayerMenuActions.rulerAction(id)?.let { layerMenu.ruler(layerId, it) }
                LayerMenuActions.frameAction(id)?.let { layerMenu.frame(layerId.takeUnless { _ -> it == FrameAction.CREATE }, it) }
            }
        }
    }

    override fun enabled(id: String, editor: EditorCommandHandlers): Boolean {
        val layer = layer()
        return when (id) {
            CommandCatalog.CLIP_LAYER -> layer?.canClipToBelow() == true
            CommandCatalog.MERGE_SELECTED -> selectedLayers().isNotEmpty()
            CommandCatalog.UNGROUP_LAYERS -> layer?.role == LayerRole.FOLDER
            CommandCatalog.EXPAND_SELECTION, CommandCatalog.FEATHER_SELECTION, CommandCatalog.CLEAR_OUTSIDE,
            CommandCatalog.FREE_TRANSFORM, in app.inkloom.settings.TransformModeCommands.ids -> canvas()?.hasActiveSelection() == true
            CommandCatalog.ROTATE_CANVAS_CLOCKWISE, CommandCatalog.ROTATE_CANVAS_COUNTERCLOCKWISE, CommandCatalog.ROTATE_CANVAS_180 -> editor.canFlipCanvas()
            CommandCatalog.RELOAD_WORKSPACE -> panels?.let { WorkspaceCarry.reloadTarget(it.currentWorkspace, it.namedLayouts) } != null
            in app.inkloom.brushpresetv5.BrushDensityCommands.ids -> densityStep(id) != null
            CommandCatalog.RASTERIZE -> layer != null && LayerMenuActions.canRasterize(layer) &&
                !app.inkloom.document.LayerHierarchy.effectiveLocked(page().layers, layer)
            CommandCatalog.SHOW_LAYER -> layer != null
            in animationIds -> animation.enabled(id)
            else -> LayerMenuActions.rulerAction(id)?.let { layer != null && it.availableOn(layer) }
                ?: LayerMenuActions.frameAction(id)?.let { layer != null && LayerMenuActions.frameAvailable(page(), layer, it) }
                ?: true
        }
    }

    override fun selected(id: String, editor: EditorCommandHandlers): Boolean {
        val layer = layer()
        return when (id) {
            CommandCatalog.CLIP_LAYER -> layer?.clippedToBelow == true
            CommandCatalog.LOCK_LAYER -> layer?.locked == true
            CommandCatalog.LOCK_TRANSPARENT -> layer?.alphaLock == true
            CommandCatalog.REFERENCE_LAYER -> layer?.reference == true
            CommandCatalog.DRAFT_LAYER -> layer?.draft == true
            CommandCatalog.QUICK_MASK -> canvas()?.quickMaskActive == true
            CommandCatalog.TRANSPARENT_COLOR -> canvas()?.let { TransparentInk.isTransparent(it.inkColor) } == true
            CommandCatalog.AUTO_SELECT_TOOL -> editor.tool() == EditorTool.SELECT && canvas()?.selectionShape == SelectionShape.MAGIC_WAND
            CommandCatalog.OBJECT_TOOL -> editor.tool() == EditorTool.SELECT && canvas()?.selectionShape == SelectionShape.OBJECT
            CommandCatalog.FILL_OR_GRADIENT_TOOL -> editor.tool() == EditorTool.FILL || editor.tool() == EditorTool.GRADIENT
            CommandCatalog.CORRECT_LINE_TOOL -> editor.tool() == EditorTool.CORRECT_LINE
            CommandCatalog.MOVE_LAYER_TOOL -> ViewToolSelection.current == ViewToolKind.MOVE_LAYER
            CommandCatalog.SELECT_LAYER_TOOL -> canvas()?.layerPickMode == true
            CommandCatalog.FIGURE_CYCLE_TOOL -> editor.tool() == EditorTool.SHAPE || editor.tool() == EditorTool.FRAME || editor.tool() == EditorTool.RULER
            CommandCatalog.REFER_MULTIPLE -> bridge?.appSettings?.let { ToolReference.of(it, editor.tool()) }.let { it != null && it != app.inkloom.settings.ReferenceTarget.ACTIVE_LAYER }
            CommandCatalog.LAYER_COLOR -> layer?.colorReplacement != null
            in app.inkloom.settings.FigureInputCommands.ids -> bridge?.appSettings?.let { app.inkloom.settings.FigureInputCommands.isOn(id, it, editor.tool()) } == true
            CommandCatalog.SHOW_LAYER -> layer?.visible == true
            in animationIds -> animation.selected(id)
            else -> CommandCatalog.popupPanel(id)?.let { it == panels?.penPopup?.first }
                ?: CommandCatalog.blendMode(id)?.let { it == layer?.blendMode }
                ?: LayerMenuActions.rulerAction(id)?.let { layer != null && it.checkedOn(layer) }
                ?: LayerMenuActions.frameAction(id)?.let { it == FrameAction.TOGGLE_OUTSIDE && layer?.outsideFrame == true }
                ?: false
        }
    }

    /** The active brush and its preset after [id]'s density step, or null when it has nothing that step changes. */
    private fun densityStep(id: String): Pair<app.inkloom.model.ImportedBrush, app.inkloom.brushpresetv5.BrushPresetV5>? {
        val brush = activeBrush()?.takeIf { it.toolBinding.role == app.inkloom.model.BrushToolRole.PAINT } ?: return null
        val preset = brush.v5PresetJson?.let(app.inkloom.brushpresetv5.BrushPresetV5Codec::decodeOrNull) ?: return null
        return app.inkloom.brushpresetv5.BrushDensityCommands.stepped(id, preset)?.let { brush to it }
    }

    private fun merge(operation: RasterLayerMergeOperation) {
        val layerId = activeLayerId()
        canvas()?.requestLayerMerge(RasterLayerMergeRequest(operation, layerId, selectedLayers() + layerId))
    }

    /** One step on the layer opacity bar: a preview and its commit, as a drag that ends there. */
    private fun stepOpacity(delta: Float) {
        val layer = layer() ?: return
        appearance.handle(layer.id, LayerOpacityAction.Preview((layer.opacity + delta).coerceIn(0f, 1f)))
        appearance.handle(layer.id, LayerOpacityAction.Commit)
    }

    /** Chooses the selection tool unless it is the tool already (choosing it again would leave it). */
    private fun selectionTool(editor: EditorCommandHandlers) {
        if (editor.tool() != EditorTool.SELECT) editor.chooseTool(EditorTool.SELECT)
    }

    private companion object {
        const val OPACITY_STEP = .1f
    }
}

/**
 * Waits on frames until the editor has been settled for two in a row, so a replayed step sees
 * what the step before it published; gives up after [limit] frames.
 */
internal class SettlePacer(
    private val settled: () -> Boolean,
    private val nextFrame: (() -> Unit) -> Unit,
    private val limit: Int = 600,
) : StepPacer {
    override fun then(next: () -> Unit, giveUp: () -> Unit) = wait(0, 0, next, giveUp)

    private fun wait(frames: Int, stable: Int, next: () -> Unit, giveUp: () -> Unit) {
        nextFrame {
            val now = if (settled()) stable + 1 else 0
            when {
                now >= SETTLED_FRAMES -> next()
                frames + 1 >= limit -> giveUp()
                else -> wait(frames + 1, now, next, giveUp)
            }
        }
    }

    private companion object {
        const val SETTLED_FRAMES = 2
    }
}

/** Runs [block] on the next display frame. */
internal fun onNextFrame(block: () -> Unit) = Choreographer.getInstance().postFrameCallback { block() }
