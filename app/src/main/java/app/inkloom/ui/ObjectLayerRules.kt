package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import app.inkloom.document.InkPage
import app.inkloom.document.LayerHierarchy
import app.inkloom.document.PageElement
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ObjectKinds
import app.inkloom.settings.ObjectToolSettings

/**
 * The page's layers as the Object tool and Select layer see them, for the canvas's taps: which
 * layers Select layer may land on, which the Object tool may switch to, and the folder Select
 * folders picks instead.
 */
internal object ObjectLayerRules {
    @Volatile var selectLayerTakes: (String) -> Boolean = { true }
        private set
    @Volatile var objectTakes: (String) -> Boolean = { true }
        private set
    @Volatile var pickedFor: (String) -> String = { it }
        private set
    private var cached: Pair<String?, ObjectToolSettings> = null to ObjectToolSettings()

    /** The Object tool settings in [settings], decoded once per change. */
    fun objectTool(settings: AppSettings): ObjectToolSettings = cached.takeIf { it.first == settings.canvasPreferences }?.second
        ?: CanvasPreferences.decode(settings.canvasPreferences).objectTool.also { cached = settings.canvasPreferences to it }

    /** Whether the Object tool may take [element] (kinds CSP lacks, such as sticky notes, always). */
    fun takes(element: PageElement, settings: AppSettings): Boolean =
        ObjectKinds.of(element)?.let { it in objectTool(settings).selectable } ?: true

    fun update(page: InkPage, settings: AppSettings) {
        val o = objectTool(settings)
        val layers = page.layers
        val byId = layers.associateBy { it.id }
        val kinds = layers.associate { it.id to ObjectKinds.of(it, page.elements) }
        selectLayerTakes = { id ->
            val layer = byId[id]
            layer == null || ObjectKinds.selectLayerTakes(o, layer, kinds.getValue(id), LayerHierarchy.effectiveLocked(layers, layer))
        }
        objectTakes = { id -> kinds[id]?.let { it in o.selectable } ?: true }
        pickedFor = { id -> byId[id]?.takeIf { o.selectFolders }?.let { LayerHierarchy.ancestors(layers, it).lastOrNull()?.id } ?: id }
    }
}

/** Keeps [ObjectLayerRules] on [page] under [settings]. */
@Composable
internal fun ObjectLayerRulesSync(page: InkPage, settings: AppSettings) {
    SideEffect { ObjectLayerRules.update(page, settings) }
}

/**
 * CSP's Operation of transparent part > Switch to a different layer: a tap where the current layer
 * has nothing drawn moves the Object tool onto the topmost selectable layer drawn there. True when it moved.
 */
internal fun InkCanvasView.objectSwitchLayer(x: Float, y: Float): Boolean {
    if (!ActiveCanvasPreferences.value.objectTool.switchLayer) return false
    val candidates = layerCandidatesAt(x, y)
    if (candidates.isEmpty() || activeLayerId in candidates) return false
    val target = candidates.firstOrNull(ObjectLayerRules.objectTakes) ?: return false
    activeLayerId = target
    onLayerPickCandidates(listOf(ObjectLayerRules.pickedFor(target)))
    return true
}
