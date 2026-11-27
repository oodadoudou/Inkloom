package app.inkloom.ui

import app.inkloom.document.DocumentAssetService
import app.inkloom.document.GeneratedLayerEdits
import app.inkloom.document.InkPage
import app.inkloom.document.LayerGenerator
import app.inkloom.document.PageGeometryEdit
import app.inkloom.settings.UiLanguage
import kotlinx.coroutines.CoroutineScope

/**
 * CSP's Create gradient layer: the gradient tool's drag becomes a new gradient layer above the editing
 * one, masked to the selection, editable afterwards as the layer menu's gradient layers are. One undo step.
 */
internal fun createGradientLayer(
    scope: CoroutineScope, view: InkCanvasView, page: () -> InkPage, assets: DocumentAssetService,
    generator: LayerGenerator.Gradient, language: UiLanguage,
    apply: (PageGeometryEdit, Boolean) -> Boolean, setBusy: (Boolean) -> Unit, onCreated: (String) -> Unit,
) {
    var createdId: String? = null
    val baseName = generatedLayerName(generator, language)
    val target = view.activeLayerId
    val selection = view.selectionMaskSurfaceSnapshot()
    applyPreparedPageEdit(scope, view, page, { current ->
        val names = current.layers.mapTo(hashSetOf()) { it.name }
        val name = generateSequence(1) { it + 1 }.map { "$baseName $it" }.first { it !in names }
        GeneratedLayerEdits.create(assets, current, target, generator, name, selection).also { prepared ->
            createdId = prepared.edit.after.layers.firstOrNull { layer -> current.layers.none { it.id == layer.id } }?.id
        }
    }, apply, setBusy) { createdId?.let { id -> view.clearSelection(); onCreated(id) } }
}
