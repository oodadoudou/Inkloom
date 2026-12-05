package app.inkloom.settings

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerGenerator
import app.inkloom.document.PageElement
import kotlinx.serialization.Serializable

/** CSP's Selectable object kinds for the Object tool (3D aside). */
@Serializable
enum class SelectableObject { RASTER, IMAGE_MATERIAL, TEXT, CAMERA, VECTOR, BALLOON, FRAME, GRADIENT, FILL, RULER, EFFECT_LINES }

/**
 * CSP's Object tool Operation settings and the Select layer sub tool's options, with CSP's defaults:
 * a tap on a transparent part switches to the layer drawn there, every kind is selectable, folders
 * are not, and Select layer skips only fill layers.
 */
@Serializable
data class ObjectToolSettings(
    /** Operation of transparent part > Switch to a different layer (CSP's ObjectAllLayer). */
    val switchLayer: Boolean = true,
    val selectable: Set<SelectableObject> = SelectableObject.entries.toSet(),
    /** Select folders: a tap selects the topmost folder holding the layer. */
    val selectFolders: Boolean = false,
    val skipText: Boolean = false,
    val skipDraft: Boolean = false,
    val skipLocked: Boolean = false,
    val skipFill: Boolean = true,
    /** When a frame border folder is selected: Snap to other frame borders (CSP's ObjectComicFrameSnap). */
    val frameSnap: Boolean = true,
    /** Always show frame: a guide frame around the drawn area of the selected layers. */
    val alwaysShowFrame: Boolean = false,
    /** Change line width with scale: scaling lines and objects with the Object tool scales their line width too (CSP's ObjectVectorChangeWidth, off). */
    val changeLineWidth: Boolean = false,
    /** Selection mode (CSP's ObjectSelectType, New selection). */
    val selectionMode: ObjectSelectionMode = ObjectSelectionMode.NEW,
    /** Select area by dragging: a drag from an empty spot selects the objects the rectangle touches (on, as CSP). */
    val areaDrag: Boolean = true,
    /** What Select area by dragging selects: objects, layers or vector control points. */
    val areaDragTarget: ObjectAreaTarget = ObjectAreaTarget.OBJECT,
)

/** CSP's targets of Select area by dragging. */
@Serializable
enum class ObjectAreaTarget { OBJECT, LAYER, CONTROL_POINT }

/** Which [SelectableObject] a layer or an object is, as CSP's Selectable object sorts them. */
object ObjectKinds {
    /** The kind of [layer], whose objects are [elements]. */
    fun of(layer: InkLayer, elements: List<PageElement>): SelectableObject = when {
        layer.cameraFolder -> SelectableObject.CAMERA
        layer.frame != null || layer.frameBorderOf != null -> SelectableObject.FRAME
        else -> when (layer.generator) {
            is LayerGenerator.Fill, is LayerGenerator.Tone -> SelectableObject.FILL
            is LayerGenerator.Gradient -> SelectableObject.GRADIENT
            is LayerGenerator.EffectLines -> SelectableObject.EFFECT_LINES
            is LayerGenerator.ImageMaterial -> SelectableObject.IMAGE_MATERIAL
            else -> when {
                layer.vector != null -> SelectableObject.VECTOR
                else -> elements.firstNotNullOfOrNull { element -> of(element).takeIf { element.layerId == layer.id } } ?: SelectableObject.RASTER
            }
        }
    }

    fun of(element: PageElement): SelectableObject? = when (element) {
        is PageElement.Text -> SelectableObject.TEXT
        is PageElement.Balloon -> SelectableObject.BALLOON
        is PageElement.Image -> SelectableObject.IMAGE_MATERIAL
        is PageElement.Fill -> SelectableObject.FILL
        else -> null
    }

    /** Whether Select layer may land on [layer] under [settings]: text, draft, locked and fill layers can be skipped. */
    fun selectLayerTakes(settings: ObjectToolSettings, layer: InkLayer, kind: SelectableObject, locked: Boolean): Boolean =
        !(settings.skipText && kind == SelectableObject.TEXT) && !(settings.skipDraft && layer.draft) &&
            !(settings.skipLocked && locked) && !(settings.skipFill && kind == SelectableObject.FILL)
}
