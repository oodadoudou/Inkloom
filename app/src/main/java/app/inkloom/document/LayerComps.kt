package app.inkloom.document

import kotlinx.serialization.Serializable
import java.util.UUID

/** How one layer looks in a layer comp. */
@Serializable
data class LayerCompState(
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val passThrough: Boolean = false,
)

/** CSP's layer comp: a named look of the page's layers, keyed by layer ID. */
@Serializable
data class LayerComp(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val states: Map<String, LayerCompState> = emptyMap(),
)

object LayerComps {
    const val MAX_COMPS = 50

    fun stateOf(layer: InkLayer) = LayerCompState(layer.visible, layer.opacity, layer.blendMode, layer.passThrough)

    /** The page's current look under [name]. */
    fun capture(page: InkPage, name: String, id: String = UUID.randomUUID().toString()): LayerComp =
        LayerComp(id, name.trim().take(48), page.layers.associate { it.id to stateOf(it) })

    /**
     * The page with [comp]'s look. Layers the comp does not know keep theirs, as CSP keeps new
     * layers; the background only shows or hides. A solo view ends, since the comp sets visibility.
     */
    fun apply(page: InkPage, comp: LayerComp): InkPage = page.copy(
        layers = page.layers.map { layer -> comp.states[layer.id]?.let { applied(page, layer, it) } ?: layer },
        soloLayerId = null,
        soloKeptLayerIds = emptySet(),
        soloVisibilityBefore = emptyMap(),
    )

    /** Whether the page looks as [comp] says. */
    fun matches(page: InkPage, comp: LayerComp): Boolean =
        page.layers.all { layer -> comp.states[layer.id]?.let { applied(page, layer, it) == layer } ?: true }

    private fun applied(page: InkPage, layer: InkLayer, state: LayerCompState): InkLayer =
        if (layer.role == LayerRole.BACKGROUND) layer.copy(visible = state.visible) else layer.copy(
            visible = state.visible,
            opacity = state.opacity.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: layer.opacity,
            blendMode = state.blendMode,
            passThrough = state.passThrough && LayerGroupPolicy.canPassThrough(page.layers, layer.id),
        )
}

/** Switching to a layer comp, as one undoable step that touches only the layers' looks and solo. */
data class LayerCompApplyEdit(
    override val layerId: String,
    val before: Map<String, LayerCompState>,
    val after: Map<String, LayerCompState>,
    val beforeSoloLayerId: String?,
    val beforeSoloRestore: Map<String, Boolean>,
    val beforeSoloKept: Set<String> = emptySet(),
) : LayerAppearanceEdit {
    override val isNoOp: Boolean get() = before == after && beforeSoloLayerId == null

    override fun apply(page: InkPage, undo: Boolean): InkPage? {
        val expected = if (undo) after else before
        val replacement = if (undo) before else after
        if (page.layers.any { layer -> expected[layer.id]?.let { it != LayerComps.stateOf(layer) } == true }) return null
        if (undo && page.soloLayerId != null) return null
        if (!undo && page.soloLayerId != beforeSoloLayerId) return null
        return page.copy(
            layers = page.layers.map { layer -> replacement[layer.id]?.let {
                layer.copy(visible = it.visible, opacity = it.opacity, blendMode = it.blendMode, passThrough = it.passThrough)
            } ?: layer },
            soloLayerId = if (undo) beforeSoloLayerId else null,
            soloKeptLayerIds = if (undo) beforeSoloKept else emptySet(),
            soloVisibilityBefore = if (undo) beforeSoloRestore else emptyMap(),
        )
    }

    companion object {
        /** The edit that switches [page] to [comp], or null when the page has no layers. */
        fun create(page: InkPage, comp: LayerComp): LayerCompApplyEdit? {
            val target = page.layers.firstOrNull() ?: return null
            val applied = LayerComps.apply(page, comp)
            val changed = page.layers.zip(applied.layers).filter { (old, new) -> old != new }
            return LayerCompApplyEdit(target.id,
                changed.associate { (old, _) -> old.id to LayerComps.stateOf(old) },
                changed.associate { (_, new) -> new.id to LayerComps.stateOf(new) },
                page.soloLayerId, page.soloVisibilityBefore, page.soloKeptLayerIds)
        }
    }
}
