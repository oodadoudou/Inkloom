package app.inkloom.ui

import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.FrameNames
import app.inkloom.document.InkPage
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.document.PagePoint
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.document.ViewportState
import app.inkloom.document.ViewportTransform
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * The material palette docked beside the canvas: the library with its folders, tags and search.
 * Double-tap or Place puts a material in the middle of the page; a long press picks it up to drop
 * it anywhere on the page.
 */
@Composable
internal fun MaterialsPanel(language: UiLanguage, assets: DocumentAssetService, layerId: String,
    onPlain: ((InkPage) -> InkPage?) -> Unit, onPrepared: ((InkPage) -> PreparedPageGeometry) -> Unit,
    dropPoint: (Offset) -> PagePoint?) {
    val host = LocalMaterialHost.current ?: return
    fun tr(en: String, zh: String) = language.text(en, zh)
    val names = MaterialPlacementNames(FrameNames(tr("Frame", "分格"), tr("Layer 1", "图层 1"), tr("Frame border", "分格框线")))
    fun place(material: Material, at: PagePoint) = when {
        material.kind == MaterialKind.TEMPLATE -> host.addPage(material)
        MaterialPlacementEdits.needsPreparation(material) -> onPrepared { page -> MaterialPlacementEdits.prepared(assets, page, material, layerId, names) }
        else -> onPlain { page -> MaterialPlacementEdits.plain(page, material, at, layerId) }
    }
    val actions = host.actions(onPlace = { place(it, PagePoint.CENTER) },
        onDrop = { material, window -> dropPoint(window)?.takeIf { it.onPage }?.let { place(material, it) } },
        onPlaceLayer = { material -> onPrepared { page -> MaterialPlacementEdits.imageLayer(assets, page, material, layerId) } })
    MaterialLibraryPane(host.shelf, ::tr, actions, Modifier.fillMaxSize().padding(8.dp), fill = true)
}

/** Where a point in window coordinates falls on the page shown by [view], or null when it is outside the view. */
internal fun canvasDropPoint(view: View, window: Offset, viewport: ViewportState): PagePoint? {
    if (view.width <= 0 || view.height <= 0) return null
    val location = IntArray(2).also(view::getLocationInWindow)
    val x = window.x - location[0]; val y = window.y - location[1]
    if (x !in 0f..view.width.toFloat() || y !in 0f..view.height.toFloat()) return null
    val (pageX, pageY) = ViewportTransform.viewToPage(x, y, view.width.toFloat(), view.height.toFloat(), viewport)
    return PagePoint(pageX / view.width, pageY / view.height)
}
