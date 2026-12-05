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
import app.inkloom.settings.SelectableObject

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
    /** The topmost layer with a ruler line within reach of a page point (fractions; reach in page units). */
    @Volatile var rulerAt: (Float, Float, Float) -> Pair<String, Int>? = { _, _, _ -> null }
        private set
    /** The page's width in page units, for reaches given on screen. */
    @Volatile var pageWidth = 1f
        private set
    /** The ruler the Object tool last picked: its layer and index among the layer's rulers. */
    @Volatile var pickedRuler: Pair<String, Int>? = null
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
        // A frame border's line layer stands for its frame border folder.
        pickedFor = { id -> byId[id]?.takeIf { o.selectFolders }?.let { LayerHierarchy.ancestors(layers, it).lastOrNull()?.id } ?: byId[id]?.frameBorderOf ?: id }
        // Taps come in fractions of the visible (cropped) page; rulers keep whole-page fractions.
        val ruled = layers.filter { LayerHierarchy.effectiveVisible(layers, it) && it.rulers?.visible == true && it.rulers.shapes.isNotEmpty() }.asReversed()
            .map { it.id to RulerCrop.project(it.rulers!!, page.crop).shapes }
        val width = app.inkloom.document.PageCropTransform.visibleWidth(page); val height = app.inkloom.document.PageCropTransform.visibleHeight(page)
        pageWidth = width
        rulerAt = { x, y, reach -> ruled.firstNotNullOfOrNull { (id, shapes) -> ObjectRulerHit.index(shapes, x * width, y * height, reach, width, height)?.let { id to it } } }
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
    // A tap on a ruler line picks that ruler (CSP's Selectable object > Ruler).
    val ruler = ObjectLayerRules.rulerAt(x, y, objectRulerReach()).takeIf { SelectableObject.RULER in ActiveCanvasPreferences.value.objectTool.selectable }
    if (ruler != null) {
        ObjectLayerRules.pickedRuler = ruler
        if (ruler.first == activeLayerId) return false
        activeLayerId = ruler.first
        onLayerPickCandidates(listOf(ruler.first))
        return true
    }
    val candidates = layerCandidatesAt(x, y)
    if (candidates.isEmpty() || activeLayerId in candidates) return false
    val target = candidates.firstOrNull(ObjectLayerRules.objectTakes) ?: return false
    activeLayerId = target
    onLayerPickCandidates(listOf(ObjectLayerRules.pickedFor(target)))
    return true
}

/** How near a tap must come to a ruler line, in page units: about ten density pixels on screen. */
private fun InkCanvasView.objectRulerReach(): Float =
    OBJECT_RULER_REACH_DP * resources.displayMetrics.density / viewportScale.coerceAtLeast(.01f) * (ObjectLayerRules.pageWidth / width.coerceAtLeast(1))

private const val OBJECT_RULER_REACH_DP = 10f

/** Which of a layer's rulers passes near a page point. */
internal object ObjectRulerHit {
    /** The index of the first ruler in [shapes] whose line comes within [reach] of ([x], [y]), page units on a [width] × [height] page. */
    fun index(shapes: List<app.inkloom.document.RulerShape>, x: Float, y: Float, reach: Float, width: Float, height: Float): Int? =
        shapes.indices.firstOrNull { i ->
            val line = app.inkloom.document.RulerGeometry.polyline(shapes[i], width, height)
            (0 until line.size / 2 - 1).any { k -> distance(x, y, line[k * 2], line[k * 2 + 1], line[k * 2 + 2], line[k * 2 + 3]) <= reach }
        }

    private fun distance(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val length = dx * dx + dy * dy
        val t = if (length <= 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / length).coerceIn(0f, 1f)
        return kotlin.math.hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
