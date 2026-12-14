package app.inkloom.ui

import app.inkloom.brushpresetv5.AntiOverflowSettings
import app.inkloom.brushpresetv5.BrushOptionCommands
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.EraseSettings
import app.inkloom.brushpresetv5.VectorEraseKind
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.document.InkPage
import app.inkloom.document.KeyframeEdits
import app.inkloom.document.LayerDrop
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerPropertyToggle
import app.inkloom.document.RulerNudge
import app.inkloom.document.TimelineSteps
import app.inkloom.document.VanishingPointSnap
import app.inkloom.document.LayerOrderTargets
import app.inkloom.document.propertyEffects
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ExtraCommandCatalog
import app.inkloom.settings.vectorEraseMode
import app.inkloom.settings.withVectorEraseMode

/** What the editor gives [ExtraCommandWiring]: its state and the code its own controls run. */
internal class ExtraCommandHandlers(
    val page: () -> InkPage,
    val activeLayerId: () -> String,
    val settings: () -> AppSettings,
    val changeSettings: ((AppSettings) -> AppSettings) -> Unit,
    val activeBrush: () -> ImportedBrush?,
    val saveBrushInPlace: (ImportedBrush, BrushPresetV5) -> Unit,
    val antiAlias: (ImportedBrush, Int) -> Unit,
    val brushLocked: (ImportedBrush) -> Boolean,
    val setBrushLocked: (ImportedBrush, Boolean) -> Unit,
    val canResetBrush: (ImportedBrush) -> Boolean,
    val resetBrush: (ImportedBrush) -> Unit,
    val saveBrushInitial: (ImportedBrush) -> Unit,
    val sized: () -> Boolean,
    val brushSize: () -> Float,
    val setBrushSize: (Float) -> Unit,
    val pixelSizes: () -> Boolean,
    val opacity: () -> Float,
    val setOpacity: (Float) -> Unit,
    /** The tool's sub tools stepped by one (wrapping); false when the tool has none. */
    val stepSubtool: (Int) -> Boolean,
    val stepSubtoolGroup: (Int) -> Boolean,
    val subColorCurrent: () -> Boolean,
    val selectSubColor: (Boolean) -> Unit,
    val transparent: () -> Boolean,
    val setTransparent: (Boolean) -> Unit,
    val resetColors: () -> Unit,
    /** Copy (or cut) the selection and paste it as a new layer. */
    val copyAndPaste: (Boolean) -> Unit,
    val canCopy: () -> Boolean,
    /** Moves the view by a share of the canvas on screen, x and y in −1…1. */
    val scroll: (Int, Int) -> Unit,
    val applyPageEdit: ((InkPage) -> InkPage?) -> Boolean,
    val moveLayer: (String, LayerDrop) -> Unit,
    val setPropertyEffects: (String, LayerPropertyEffects) -> Unit,
    val viewRotation: () -> Float,
    val rotateViewTo: (Float) -> Unit,
    val resetRotateFlip: () -> Unit,
)

/** Runs the commands of [ExtraCommandCatalog]. */
internal class ExtraCommandWiring(private val h: ExtraCommandHandlers) : EditorCommandTarget {
    private val ids = ExtraCommandCatalog.commands.mapTo(hashSetOf()) { it.id }

    fun handles(id: String): Boolean = id in ids

    private fun preset(brush: ImportedBrush): BrushPresetV5? = brush.v5PresetJson?.let(BrushPresetV5Codec::decodeOrNull)

    private fun brushOption(id: String, apply: Boolean): Boolean {
        val change = BrushOptionCommands.change(id) ?: return false
        val brush = h.activeBrush() ?: return false
        val preset = preset(brush) ?: return false
        val next = BrushOptionCommands.applied(change, preset) ?: return false
        if (apply) h.saveBrushInPlace(brush, next)
        return true
    }

    private fun sizeStep(id: String): Float? {
        if (!h.sized()) return null
        val pixel = h.pixelSizes()
        val palette = app.inkloom.settings.CanvasPreferences.decode(h.settings().canvasPreferences).brushSizePalette
        return app.inkloom.settings.BrushSizeList.step(palette, h.brushSize(), up = id == ExtraCommandCatalog.SIZE_NEXT, pixel = pixel)
    }

    private fun rulerEdit(step: RulerNudge.Step): (InkPage) -> InkPage? = { page ->
        val layerId = h.activeLayerId()
        val layer = page.layers.firstOrNull { it.id == layerId }
        RulerNudge.stepped(layer?.rulers, step, page.width.toFloat(), page.height.toFloat(), rulerCenter)?.let { moved ->
            page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(rulers = moved) else it })
        }
    }

    private fun vanishEdit(index: Int, exclusive: Boolean): (InkPage) -> InkPage? = { page ->
        val layerId = h.activeLayerId()
        val layer = page.layers.firstOrNull { it.id == layerId }
        val rulers = layer?.rulers
        val ruler = rulers?.perspective
        val next = when {
            ruler == null -> null
            index < 0 -> VanishingPointSnap.toggledAll(ruler)
            exclusive -> VanishingPointSnap.exclusive(ruler, index)
            else -> VanishingPointSnap.toggled(ruler, index)
        }
        if (next == null || rulers == null) null
        else page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(rulers = rulers.copy(perspective = next)) else it })
    }

    private fun layerProperty(id: String): LayerPropertyToggle.Kind? = when (ExtraCommandCatalog.layerProperties[id]) {
        "border" -> LayerPropertyToggle.Kind.BORDER
        "tone" -> LayerPropertyToggle.Kind.TONE
        "decrease" -> LayerPropertyToggle.Kind.REDUCE_COLORS
        "texture" -> LayerPropertyToggle.Kind.TEXTURE
        "line" -> LayerPropertyToggle.Kind.LINES
        else -> null
    }

    private fun layer() = h.activeLayerId().let { id -> h.page().layers.firstOrNull { it.id == id } }

    private fun canvasPreferences() = app.inkloom.settings.CanvasPreferences.decode(h.settings().canvasPreferences)

    private fun changeCanvas(change: (app.inkloom.settings.CanvasPreferences) -> app.inkloom.settings.CanvasPreferences) =
        h.changeSettings { it.copy(canvasPreferences = change(app.inkloom.settings.CanvasPreferences.decode(it.canvasPreferences)).encode()) }

    /** Where Set rotation center of ruler put the centre the ruler turn and scale commands go round (page fractions). */
    private var rulerCenter: Pair<Float, Float>? = null

    /** The active brush's preset changed by [change] (null when it does not apply); false when nothing changed. */
    private fun presetSwitch(apply: Boolean, change: (BrushPresetV5) -> BrushPresetV5?): Boolean {
        val brush = h.activeBrush() ?: return false
        val next = preset(brush)?.let(change) ?: return false
        if (apply) h.saveBrushInPlace(brush, next)
        return true
    }

    private fun vectorEraserSwitched(preset: BrushPresetV5): BrushPresetV5? = preset.takeIf { it.output == BrushOutput.ERASE }?.let {
        val erase = it.erase ?: EraseSettings()
        it.copy(erase = erase.copy(vector = if (erase.vector == null) VectorEraseKind.TOUCHED_AREA else null))
    }

    private fun referLayerSwitched(preset: BrushPresetV5): BrushPresetV5? = preset.takeIf { it.output != BrushOutput.ERASE }?.let {
        val settings = it.antiOverflow ?: AntiOverflowSettings()
        it.copy(antiOverflow = settings.copy(enabled = !settings.enabled))
    }

    private fun runInputOrRuler(id: String) {
        val c = ExtraCommandCatalog
        when {
            id == c.VECTOR_ERASER -> presetSwitch(apply = true, ::vectorEraserSwitched)
            id == c.REFER_LAYER -> presetSwitch(apply = true, ::referLayerSwitched)
            id in c.tabletModes -> changeCanvas { it.copy(tabletInput = c.tabletModes.getValue(id)) }
            // The touch gesture icon: on, a finger works the canvas by the gestures; off, it uses the tool.
            id == c.GESTURE_TOGGLE -> h.changeSettings { it.copy(fingerDrawing = !it.fingerDrawing) }
            id == c.RULER_ROTATE_CENTER -> PenPagePosition.point?.let { rulerCenter = it }
            id == c.LAYER_PROPERTY_DEFAULT -> layer()?.let { layer -> changeCanvas { it.copy(layerPropertyDefaults = it.layerPropertyDefaults.registered(layer.propertyEffects)) } }
        }
    }

    override fun run(id: String, editor: EditorCommandHandlers) {
        val c = ExtraCommandCatalog
        val brush = h.activeBrush()
        when {
            BrushOptionCommands.change(id) != null -> brushOption(id, apply = true)
            id == c.SIZE_PREVIOUS || id == c.SIZE_NEXT -> sizeStep(id)?.let(h.setBrushSize)
            id in app.inkloom.settings.VectorPinchCommands.ids -> h.changeSettings { app.inkloom.settings.VectorPinchCommands.stepped(it, id) }
            id in c.opacities -> if (h.sized()) h.setOpacity(c.opacities.getValue(id))
            id in c.antiAliasModes -> brush?.let { h.antiAlias(it, c.antiAliasModes.getValue(id)) }
            id in c.vectorEraseModes -> h.changeSettings { it.withVectorEraseMode(c.vectorEraseModes.getValue(id)) }
            id in c.selectionModes -> h.changeSettings { it.copy(selectionMode = c.selectionModes.getValue(id)) }
            id == c.FILL_ANTI_ALIAS -> h.changeSettings { it.copy(fillAntiAlias = !it.fillAntiAlias) }
            id == c.FILL_CONTIGUOUS -> h.changeSettings { it.copy(fillEnclosedTransparent = false, fillConnectedOnly = !(it.fillEnclosedTransparent || it.fillConnectedOnly)) }
            id == c.FILL_CLOSE_GAP -> h.changeSettings { it.copy(fillCloseGapPixels = if (it.fillCloseGapPixels > 0f) 0f else FILL_CLOSE_GAP_ON) }
            id == c.FILL_AREA_SCALING -> h.changeSettings { it.copy(fillAreaScalingPixels = if (it.fillAreaScalingPixels != 0f) 0f else FILL_AREA_SCALING_ON) }
            id == c.SUBTOOL_PREVIOUS || id == c.SUBTOOL_NEXT -> h.stepSubtool(if (id == c.SUBTOOL_NEXT) 1 else -1)
            id == c.SUBTOOL_PREVIOUS_GROUP || id == c.SUBTOOL_NEXT_GROUP -> h.stepSubtoolGroup(if (id == c.SUBTOOL_NEXT_GROUP) 1 else -1)
            id == c.SUBTOOL_LOCK -> brush?.let { h.setBrushLocked(it, !h.brushLocked(it)) }
            id == c.SUBTOOL_RESET -> brush?.takeIf(h.canResetBrush)?.let(h.resetBrush)
            id == c.SUBTOOL_SET_INITIAL -> brush?.let(h.saveBrushInitial)
            else -> runColorOrPage(id)
        }
    }

    private fun runColorOrPage(id: String) {
        val c = ExtraCommandCatalog
        when {
            id == c.CHANGE_CURRENT_COLOR -> { h.setTransparent(false); h.selectSubColor(!h.subColorCurrent()) }
            id == c.CHANGE_COLOR_TRANSPARENT -> h.setTransparent(!h.transparent())
            // Main, sub, transparent, round again.
            id == c.NEXT_COLOR -> when {
                h.transparent() -> { h.setTransparent(false); h.selectSubColor(false) }
                h.subColorCurrent() -> h.setTransparent(true)
                else -> h.selectSubColor(true)
            }
            id == c.MAIN_COLOR -> { h.setTransparent(false); h.selectSubColor(false) }
            id == c.SUB_COLOR -> { h.setTransparent(false); h.selectSubColor(true) }
            id == c.MAIN_AND_TRANSPARENT || id == c.SUB_AND_TRANSPARENT -> {
                val sub = id == c.SUB_AND_TRANSPARENT
                if (h.subColorCurrent() == sub && !h.transparent()) h.setTransparent(true)
                else { h.setTransparent(false); h.selectSubColor(sub) }
            }
            id == c.RESET_COLORS -> h.resetColors()
            id == c.CUT_AND_PASTE || id == c.COPY_AND_PASTE -> h.copyAndPaste(id == c.CUT_AND_PASTE)
            id in c.scrolls -> c.scrolls.getValue(id).let { (x, y) -> h.scroll(x, y) }
            id in c.rulerSteps -> h.applyPageEdit(rulerEdit(c.rulerSteps.getValue(id)))
            id in c.vanishingSnaps -> c.vanishingSnaps.getValue(id).let { (index, exclusive) -> h.applyPageEdit(vanishEdit(index, exclusive)) }
            id in c.layerProperties -> {
                val layer = layer() ?: return
                h.setPropertyEffects(layer.id, LayerPropertyToggle.toggled(layer.propertyEffects, layerProperty(id) ?: return, canvasPreferences().layerPropertyDefaults))
            }
            id == c.LAYER_TO_FRONT -> LayerOrderTargets.toFront(h.page(), h.activeLayerId())?.let { h.moveLayer(h.activeLayerId(), it) }
            id == c.LAYER_TO_BACK -> LayerOrderTargets.toBack(h.page(), h.activeLayerId())?.let { h.moveLayer(h.activeLayerId(), it) }
            id == c.LAYER_FORWARD || id == c.LAYER_BACKWARD ->
                LayerOrderTargets.step(h.page(), h.activeLayerId(), if (id == c.LAYER_FORWARD) 1 else -1)?.let { h.moveLayer(h.activeLayerId(), it) }
            id == c.PALETTE_COLOR_ON_FOLDER || id == c.PALETTE_COLOR_ON_CANVAS -> {
                val target = layer() ?: return
                val folder = id == c.PALETTE_COLOR_ON_FOLDER
                if (folder && target.parentId == null) return
                h.applyPageEdit { page -> page.copy(layers = page.layers.map { if (it.id != target.id) it
                    else if (folder) it.copy(paletteColorOnFolder = !it.paletteColorOnFolder) else it.copy(paletteColorOnCanvas = !it.paletteColorOnCanvas) }) }
            }
            id in c.viewRotations -> h.rotateViewTo(c.viewRotations.getValue(id))
            id == c.VIEW_RESET_ROTATE_FLIP -> h.resetRotateFlip()
            id == c.PREVIOUS_TIMELINE || id == c.NEXT_TIMELINE -> h.applyPageEdit { TimelineSteps.stepped(it, if (id == c.NEXT_TIMELINE) 1 else -1) }
            id == c.DELETE_ALL_KEYFRAMES -> h.applyPageEdit { KeyframeEdits.deleteAll(it, h.activeLayerId()) }
            else -> runInputOrRuler(id)
        }
    }

    override fun enabled(id: String, editor: EditorCommandHandlers): Boolean {
        val c = ExtraCommandCatalog
        val brush = h.activeBrush()
        val layer = layer()
        return when {
            BrushOptionCommands.change(id) != null -> brushOption(id, apply = false)
            id == c.SIZE_PREVIOUS || id == c.SIZE_NEXT -> sizeStep(id) != null
            id in c.opacities -> h.sized()
            id in c.antiAliasModes || id == c.SUBTOOL_LOCK || id == c.SUBTOOL_SET_INITIAL -> brush != null
            id == c.SUBTOOL_RESET -> brush != null && h.canResetBrush(brush)
            id == c.CUT_AND_PASTE || id == c.COPY_AND_PASTE -> h.canCopy()
            id in c.rulerSteps -> layer?.rulers?.isEmpty == false
            id in c.vanishingSnaps -> layer?.rulers?.perspective?.let { ruler ->
                val index = c.vanishingSnaps.getValue(id).first
                index < ruler.count
            } == true
            id in c.layerProperties -> layer != null
            id == c.LAYER_TO_FRONT -> LayerOrderTargets.toFront(h.page(), h.activeLayerId()) != null
            id == c.LAYER_TO_BACK -> LayerOrderTargets.toBack(h.page(), h.activeLayerId()) != null
            id == c.LAYER_FORWARD || id == c.LAYER_BACKWARD ->
                LayerOrderTargets.step(h.page(), h.activeLayerId(), if (id == c.LAYER_FORWARD) 1 else -1) != null
            id == c.PREVIOUS_TIMELINE || id == c.NEXT_TIMELINE -> h.page().timelines.others.isNotEmpty()
            id == c.PALETTE_COLOR_ON_FOLDER -> layer?.parentId != null
            id == c.PALETTE_COLOR_ON_CANVAS -> layer != null
            id == c.DELETE_ALL_KEYFRAMES -> layer?.motion?.let { it.keys.isNotEmpty() || it.maskKeys.isNotEmpty() } == true
            id == c.VECTOR_ERASER -> presetSwitch(apply = false, ::vectorEraserSwitched)
            id == c.REFER_LAYER -> presetSwitch(apply = false, ::referLayerSwitched)
            id == c.RULER_ROTATE_CENTER -> layer?.rulers?.isEmpty == false && PenPagePosition.point != null
            id == c.LAYER_PROPERTY_DEFAULT -> layer?.propertyEffects?.isEmpty == false
            else -> true
        }
    }

    override fun selected(id: String, editor: EditorCommandHandlers): Boolean {
        val c = ExtraCommandCatalog
        val settings = h.settings()
        val brush = h.activeBrush()
        return when {
            BrushOptionCommands.change(id) != null -> {
                val preset = brush?.let(::preset) ?: return false
                BrushOptionCommands.checked(BrushOptionCommands.change(id)!!, preset)
            }
            id in c.opacities -> h.sized() && kotlin.math.abs(h.opacity() - c.opacities.getValue(id)) < .005f
            id in c.antiAliasModes -> brush?.antiAliasMode == c.antiAliasModes.getValue(id)
            id in c.vectorEraseModes -> settings.vectorEraseMode == c.vectorEraseModes.getValue(id)
            id in c.selectionModes -> settings.selectionMode == c.selectionModes.getValue(id)
            id == c.FILL_ANTI_ALIAS -> settings.fillAntiAlias
            id == c.FILL_CONTIGUOUS -> settings.fillEnclosedTransparent || settings.fillConnectedOnly
            id == c.FILL_CLOSE_GAP -> settings.fillCloseGapPixels > 0f
            id == c.FILL_AREA_SCALING -> settings.fillAreaScalingPixels != 0f
            id == c.SUBTOOL_LOCK -> brush != null && h.brushLocked(brush)
            id == c.MAIN_COLOR -> !h.transparent() && !h.subColorCurrent()
            id == c.SUB_COLOR -> !h.transparent() && h.subColorCurrent()
            id in c.layerProperties -> layerProperty(id)?.let { LayerPropertyToggle.isOn(layer()?.propertyEffects, it) } == true
            id == c.VECTOR_ERASER -> brush?.let(::preset)?.takeIf { it.output == BrushOutput.ERASE }?.erase?.vector != null
            id == c.REFER_LAYER -> brush?.let(::preset)?.takeIf { it.output != BrushOutput.ERASE }?.antiOverflow?.enabled == true
            id in c.tabletModes -> canvasPreferences().tabletInput == c.tabletModes.getValue(id)
            id == c.GESTURE_TOGGLE -> !settings.fingerDrawing
            id == c.PALETTE_COLOR_ON_FOLDER -> layer()?.paletteColorOnFolder == true
            id == c.PALETTE_COLOR_ON_CANVAS -> layer()?.paletteColorOnCanvas == true
            id in c.viewRotations -> Math.floorMod(h.viewRotation().toInt(), 360) == c.viewRotations.getValue(id).toInt()
            id in c.vanishingSnaps -> {
                val (index, exclusive) = c.vanishingSnaps.getValue(id)
                val snap = layer()?.rulers?.perspective?.snap ?: return false
                when {
                    index < 0 -> snap.all { it }
                    exclusive -> snap.withIndex().all { (i, on) -> on == (i == index) }
                    else -> snap.getOrNull(index) == true
                }
            }
            else -> false
        }
    }

    private companion object {
        /** Close gap and Area scaling switched on from off: its own first values. */
        const val FILL_CLOSE_GAP_ON = 4f
        const val FILL_AREA_SCALING_ON = 1f
    }
}

/** The tools with a brush size and opacity when no brush preset is active. */
internal val SizedTools = setOf(app.inkloom.model.EditorTool.PEN, app.inkloom.model.EditorTool.ERASER, app.inkloom.model.EditorTool.HIGHLIGHTER)

/** One canvas scroll command moves the view by this share of the canvas on screen. */
internal const val CanvasScrollShare = .1f
