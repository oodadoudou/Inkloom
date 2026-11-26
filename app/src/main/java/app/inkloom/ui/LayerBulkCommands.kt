package app.inkloom.ui

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBulkEdits

/** CSP's Layer > Delete layers > Empty / Hidden, and Hide all visible draft layers. */
internal enum class LayerBulkAction { DELETE_EMPTY, DELETE_HIDDEN, HIDE_DRAFTS }

@Composable
internal fun layerBulkActionName(action: LayerBulkAction): String = when (action) {
    LayerBulkAction.DELETE_EMPTY -> tr("Delete empty layers", "删除空图层")
    LayerBulkAction.DELETE_HIDDEN -> tr("Delete hidden layers", "删除隐藏图层")
    LayerBulkAction.HIDE_DRAFTS -> tr("Hide all draft layers", "隐藏所有草稿图层")
}

/** The layers a delete removes, as a pending confirmation. */
internal data class LayerBulkDeletion(val action: LayerBulkAction, val layerIds: Set<String>)

/** Picks the layers a bulk delete would remove; null for Hide drafts, which needs no confirmation. */
internal fun layerBulkDeletion(action: LayerBulkAction, page: InkPage, rasterTiles: (String) -> Int?): LayerBulkDeletion? = when (action) {
    LayerBulkAction.DELETE_EMPTY -> LayerBulkDeletion(action, LayerBulkEdits.emptyLayerIds(page, rasterTiles))
    LayerBulkAction.DELETE_HIDDEN -> LayerBulkDeletion(action, LayerBulkEdits.hiddenLayerIds(page))
    LayerBulkAction.HIDE_DRAFTS -> null
}

/** Confirms a bulk delete, naming how many layers go; with none, it says so and only closes. */
@Composable
internal fun LayerBulkDeleteDialog(deletion: LayerBulkDeletion, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val count = deletion.layerIds.size
    StudioDialog(onDismissRequest = onDismiss, title = { Text(layerBulkActionName(deletion.action)) }, text = {
        Text(when {
            count == 0 && deletion.action == LayerBulkAction.DELETE_EMPTY -> tr("No empty layers", "没有空图层")
            count == 0 -> tr("No hidden layers", "没有隐藏图层")
            count == 1 -> tr("1 layer", "1 个图层")
            else -> tr("$count layers", "$count 个图层")
        })
    }, confirmButton = {
        if (count > 0) TextButton(onConfirm) { Text(tr("Delete", "删除")) } else TextButton(onDismiss) { Text(tr("OK", "确定")) }
    }, dismissButton = if (count > 0) ({ TextButton(onDismiss) { Text(tr("Cancel", "取消")) } }) else null)
}
