package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.AssistLayerEdits
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.PreparedPageGeometry
import app.inkloom.document.SmoothingIntensity
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** CSP's Edit menu smart tools, in its order: Smart Smoothing, Shading Assist, Colorize, Remove tones. */
@Composable
internal fun SmartToolMenuItems(overlays: EditorOverlays, language: UiLanguage) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioMenuItem(text = { Text(tr("Smart smoothing…", "智能平滑…")) }, onClick = { overlays.workspaceMenu = false; overlays.smartSmoothingOpen = true })
    StudioMenuItem(text = { Text(tr("Shading assist…", "阴影辅助…")) }, onClick = { overlays.workspaceMenu = false; overlays.shadingAssistOpen = true })
    StudioMenuItem(text = { Text(tr("Colorize…", "自动上色…")) }, onClick = { overlays.workspaceMenu = false; overlays.colorizeOpen = true })
    StudioMenuItem(text = { Text(tr("Remove tones: delete tones", "删除网点：删除网点")) }, onClick = { overlays.workspaceMenu = false; overlays.removeTones = false })
    StudioMenuItem(text = { Text(tr("Remove tones: change to grayscale", "删除网点：转为灰度")) }, onClick = { overlays.workspaceMenu = false; overlays.removeTones = true })
}

/** The smart tools' dialogs and one-step runs, for the editing layer. */
@Composable
internal fun SmartToolDialogs(overlays: EditorOverlays, view: InkCanvasView, page: InkPage, layerId: String, assets: DocumentAssetService,
                              language: UiLanguage, drawingColor: Int, runEdit: ((InkPage) -> PreparedPageGeometry) -> Unit) {
    if (overlays.shadingAssistOpen) ShadingAssistDialog(page, layerId, assets, language, drawingColor, { overlays.shadingAssistOpen = false }, runEdit)
    if (overlays.colorizeOpen) ColorizeDialog(page, layerId, assets, language, drawingColor, { overlays.colorizeOpen = false }, runEdit)
    if (overlays.smartSmoothingOpen) SmartSmoothingDialog(page, layerId, assets, language, view, { overlays.smartSmoothingOpen = false }, runEdit)
    overlays.removeTones?.let { grayscale ->
        val selection = remember { view.selectionSnapshot() }
        LaunchedEffect(grayscale) {
            overlays.removeTones = null
            runEdit { current -> AssistLayerEdits.removeTones(assets, current, layerId, grayscale, selection) }
        }
    }
}

/** CSP's Smart Smoothing: Intensity (Weak, Medium, Strong) and Remove noise, applied to the editing layer. */
@Composable
private fun SmartSmoothingDialog(page: InkPage, layerId: String, assets: DocumentAssetService, language: UiLanguage, view: InkCanvasView,
                                 onDismiss: () -> Unit, runEdit: ((InkPage) -> PreparedPageGeometry) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val context = LocalContext.current
    var intensity by remember { mutableStateOf(SmoothingIntensity.WEAK) }
    var removeNoise by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(true) }
    val smoothable = page.layers.any { it.id == layerId && it.rasterTileSurface != null }
    // CSP's Preview: the page as it will be, shown on the canvas while the dialog is open.
    androidx.compose.runtime.DisposableEffect(view) { onDispose { view.assistOverlay = null } }
    LaunchedEffect(intensity, removeNoise, preview, page.id, layerId) {
        if (!preview || !smoothable) { view.assistOverlay = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(150)
        val width = view.width.coerceIn(256, 2048)
        val image = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                app.inkloom.ml.SuperResolution(context).use { AssistLayerEdits.smartSmoothing(assets, page, layerId, intensity, removeNoise, it) }
                    .use { prepared -> assets.renderPageBitmap(prepared.edit.after, width) }
            }.getOrNull()
        }
        view.assistOverlay = image?.let { AssistOverlay(it, multiply = false) }
    }
    StudioDialog(onDismissRequest = onDismiss, placement = StudioDialogPlacement.CANVAS_SIDE, title = { Text(tr("Smart smoothing", "智能平滑")) }, text = {
        Column {
            StudioSegmented(listOf(tr("Weak", "弱"), tr("Medium", "中"), tr("Strong", "强")), intensity.ordinal,
                { intensity = SmoothingIntensity.entries[it] }, label = tr("Intensity", "强度"))
            StudioCheckRow(tr("Remove noise", "去除噪点"), removeNoise, { removeNoise = it })
            StudioCheckRow(tr("Preview", "预览"), preview, { preview = it })
        }
    }, confirmButton = { TextButton({
        runEdit { current -> app.inkloom.ml.SuperResolution(context).use { AssistLayerEdits.smartSmoothing(assets, current, layerId, intensity, removeNoise, it) } }
        onDismiss()
    }, enabled = smoothable) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
