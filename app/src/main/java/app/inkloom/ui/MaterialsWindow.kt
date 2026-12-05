package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.document.FrameNames
import app.inkloom.document.MaterialKind
import app.inkloom.document.PageElement
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** The material window for the layer [layerId]: what it can register, and placing through the view model. */
@Composable
internal fun MaterialsWindow(viewModel: InkloomViewModel, host: MaterialLibraryHost, layerId: String, documentId: String?, pageId: String?,
    language: UiLanguage, onDismiss: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    fun registered(name: String, error: String?) { message = error ?: language.text("Registered \"$name\"", "已登记“$name”") }
    fun registering(action: (String, String, String) -> String?): (String) -> Unit = { name ->
        if (documentId != null && pageId != null) registered(name, action(documentId, pageId, name))
    }
    val page = viewModel.currentPage()
    val layer = page?.layers?.firstOrNull { it.id == layerId }
    val register = MaterialRegistration(
        onLayer = { name ->
            if (documentId != null && pageId != null) {
                busy = true
                viewModel.registerLayerAsMaterial(documentId, pageId, layerId, name) { error -> busy = false; registered(name, error) }
            }
        },
        onPage = registering { d, p, name -> viewModel.registerPageAsTemplate(d, p, name); null },
        onAnimation = page?.let { activeAnimationFolder(it.layers, layerId) }?.let { folder -> registering { d, p, name -> viewModel.registerAnimationMaterial(d, p, folder.id, name) } },
        onFrames = page?.let { activeFrameFolder(it.layers, layerId) }?.let { folder -> registering { d, p, name -> viewModel.registerFrameMaterial(d, p, folder.id, name) } },
        onObjects = page?.takeIf { p -> p.elements.any { it.layerId == layerId && (it is PageElement.Balloon || it is PageElement.Text) } }
            ?.let { registering { d, p, name -> viewModel.registerObjectsMaterial(d, p, layerId, name) } },
        onTone = layer?.generator?.let { generator -> generatedLayerName(generator, language) to registering { d, p, name -> viewModel.registerToneMaterial(d, p, layerId, name) } },
        onSelection = MaterialSelectionSource.picture?.let { picture -> { name ->
            val bitmap = picture()
            if (bitmap == null) message = language.text("Select part of a layer first", "请先在图层上创建选区")
            else { busy = true; host.controller.addPicture(bitmap, name, "", tiling = true) { error -> busy = false; registered(name, error) } }
        } },
    )
    val names = MaterialPlacementNames(FrameNames(language.text("Frame", "分格"), language.text("Layer 1", "图层 1"), language.text("Frame border", "分格框线")))
    val actions = host.actions(onPlace = { material ->
        when {
            material.kind == MaterialKind.TEMPLATE -> documentId?.let { viewModel.addPageFromTemplate(it, material.id) }
            MaterialPlacementEdits.needsPreparation(material) -> viewModel.placePreparedMaterial(material.id, layerId, names) { error -> error?.let { message = it } }
            else -> viewModel.placeMaterial(material.id, layerId)
        }
        onDismiss()
    }, onPlaceLayer = { material ->
        viewModel.placePreparedMaterial(material.id, layerId, names, asLayer = true) { error -> error?.let { message = it } }
        onDismiss()
    })
    MaterialsDialog(host.shelf, language, busy, message, register, actions, onDismiss)
}

