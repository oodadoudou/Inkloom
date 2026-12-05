package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.settings.CommandCatalog

/**
 * The Layer menu items the layer palette runs from its menus: one set of handlers, which the
 * commands of [CommandCatalog] call too, so a key, a Quick Access button, an auto action step and
 * the menu run the same code. Each reports its command, so a pick from the menu is recorded.
 */
internal class LayerMenuActions(
    private val addVector: () -> Unit,
    private val addGenerated: (GeneratedLayerKind) -> Unit,
    private val addCorrection: (LayerAdjustmentKind) -> Unit,
    private val rasterizeLayer: (String) -> Unit,
    private val rulerAction: (String, LayerRulerAction) -> Unit,
    private val frameAction: (String?, FrameAction) -> Unit,
) {
    fun newVector() { addVector(); PerformedCommands.report(CommandCatalog.NEW_VECTOR_LAYER) }

    fun newGenerated(kind: GeneratedLayerKind) { addGenerated(kind); generatedCommand(kind)?.let(PerformedCommands.report) }

    fun newCorrection(kind: LayerAdjustmentKind) { addCorrection(kind); PerformedCommands.report(CommandCatalog.correctionLayerId(kind)) }

    fun rasterize(layerId: String) { rasterizeLayer(layerId); PerformedCommands.report(CommandCatalog.RASTERIZE) }

    fun ruler(layerId: String, action: LayerRulerAction) { rulerAction(layerId, action); PerformedCommands.report(CommandCatalog.rulerId(action.name)) }

    fun frame(layerId: String?, action: FrameAction) { frameAction(layerId, action); PerformedCommands.report(CommandCatalog.frameId(action.name)) }

    companion object {
        /** Before the editor has wired its handlers: every item does nothing. */
        val NONE = LayerMenuActions({}, {}, {}, {}, { _, _ -> }, { _, _ -> })

        /** The New layer command for [kind]; effect lines are made by their tool, not a Layer menu item. */
        fun generatedCommand(kind: GeneratedLayerKind): String? = when (kind) {
            GeneratedLayerKind.FILL -> CommandCatalog.NEW_FILL_LAYER
            GeneratedLayerKind.GRADIENT -> CommandCatalog.NEW_GRADIENT_LAYER
            GeneratedLayerKind.TONE -> CommandCatalog.NEW_TONE_LAYER
            GeneratedLayerKind.PAPER -> CommandCatalog.NEW_PAPER_LAYER
            GeneratedLayerKind.EFFECT_LINES -> null
        }

        fun generatedKind(id: String): GeneratedLayerKind? = GeneratedLayerKind.entries.firstOrNull { generatedCommand(it) == id }

        fun rulerAction(id: String): LayerRulerAction? = CommandCatalog.rulerAction(id)?.let { name -> LayerRulerAction.entries.firstOrNull { it.name == name } }

        fun frameAction(id: String): FrameAction? = CommandCatalog.frameAction(id)?.let { name -> FrameAction.entries.firstOrNull { it.name == name } }

        /** Whether the Rasterize item is on [layer]'s menu. */
        fun canRasterize(layer: InkLayer): Boolean = layer.generator != null || layer.vector != null || layer.figure != null

        /** Whether [action] can run with [layer] current, as the frame menu offers it. */
        fun frameAvailable(page: InkPage, layer: InkLayer, action: FrameAction): Boolean = when (action) {
            FrameAction.CREATE -> true
            FrameAction.TOGGLE_OUTSIDE -> layer.frameBorderOf == null && page.layers.any { it.id == layer.parentId && it.frame != null }
            else -> layer.frame != null
        }
    }
}
