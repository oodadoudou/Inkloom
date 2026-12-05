package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.document.MaterialLibrary
import app.inkloom.document.MaterialPaste
import kotlinx.coroutines.delay

/** What can be done with the selected material. */
internal class MaterialItemActions(
    val onPlace: (Material) -> Unit,
    val onUpdate: (Material) -> Unit,
    val onExport: (Material) -> Unit,
    val onDelete: (Material) -> Unit,
    /** Places an image material as an image material layer; null where that is not offered. */
    val onPlaceLayer: ((Material) -> Unit)? = null,
    /** The heart: in or out of the Favorite folder. */
    val onFavorite: ((Material) -> Unit)? = null,
)

/** The selected material: its name, folder and tags, and placing, exporting or deleting it. */
@Composable
internal fun MaterialDetails(material: Material, tree: List<String>, tr: (String, String) -> String, actions: MaterialItemActions) {
    val latest by rememberUpdatedState(material)
    var name by remember(material.id) { mutableStateOf(material.name) }
    var tags by remember(material.id) { mutableStateOf(material.tags.joinToString(", ")) }
    // Typing is saved once it pauses, so the library is not rewritten on every key.
    LaunchedEffect(material.id, name) {
        delay(SAVE_DELAY_MS)
        if (name.isNotBlank() && name.trim() != latest.name) actions.onUpdate(latest.copy(name = name))
    }
    LaunchedEffect(material.id, tags) {
        delay(SAVE_DELAY_MS)
        val parsed = MaterialLibrary.parseTags(tags)
        if (parsed != latest.tags) actions.onUpdate(latest.copy(tags = parsed))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioTextField(name, { name = it.take(80) }, tr("Name", "名称"), Modifier.weight(1f))
            FavoriteMark(material, actions.onFavorite)
            StudioButton(when {
                material.kind == MaterialKind.TEMPLATE -> tr("Add page", "添加页面")
                material.kind.isPayload -> tr("Use", "使用")
                else -> tr("Place", "置入")
            }, { actions.onPlace(latest) })
            if (material.kind == MaterialKind.IMAGE) actions.onPlaceLayer?.let { place -> StudioButton(tr("Material layer", "素材图层"), { place(latest) }) }
            DetailIcon(InkloomIcons.Share, tr("Export", "导出")) { actions.onExport(latest) }
            DetailIcon(InkloomIcons.Trash, tr("Delete", "删除")) { actions.onDelete(latest) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FolderPicker(material.folder, tree, tr, Modifier.weight(1f)) { folder -> actions.onUpdate(latest.copy(folder = folder)) }
            StudioTextField(tags, { tags = it.take(400) }, tr("Tags", "标签"), Modifier.weight(1f))
        }
        // CSP's Material property: Scale up/down sets how an image is pasted; Tiling repeats it.
        if (material.kind == MaterialKind.IMAGE) {
            val pastes = MaterialPaste.entries
            PropertyChoice(tr("Scale up/down", "放大/缩小"), pastes.map {
                when (it) {
                    MaterialPaste.ADJUST_AFTER_PASTING -> tr("Adjust after pasting", "粘贴后调整")
                    MaterialPaste.EXPAND_IN_FULL -> tr("Expand in full", "完全展开")
                    MaterialPaste.FIT_TO_SCALE -> tr("Fit to scale", "按比例适配")
                    MaterialPaste.ADJUST_TO_DESTINATION -> tr("Adjust according to destination", "根据粘贴目标调整")
                    MaterialPaste.FIT_TO_TEXT -> tr("Fit to text", "适配文字")
                }
            }, pastes.indexOf(material.paste), { actions.onUpdate(latest.copy(paste = pastes[it])) })
            PropertySwitch(tr("Tiling", "平铺"), material.tiling, { actions.onUpdate(latest.copy(tiling = it)) })
        }
    }
}

@Composable
private fun FolderPicker(folder: String, tree: List<String>, tr: (String, String) -> String, modifier: Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val top = tr("Top", "顶层")
    StudioDropdownField(folder.ifEmpty { top }.let { if (folder.isEmpty()) it else materialFolderLabel(it, tr) }, open, { open = it }, modifier) {
        (listOf("") + tree).forEach { path ->
            StudioMenuItem(text = { Text(if (path.isEmpty()) top else materialFolderLabel(path, tr)) }, leadingIcon = { Icon(InkloomIcons.Folder, null) },
                trailingIcon = if (path == folder) ({ Icon(InkloomIcons.Check, null) }) else null,
                onClick = { open = false; if (path != folder) onPick(path) })
        }
    }
}

@Composable
private fun DetailIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    HoverTooltip(label) {
        IconButton(onClick, Modifier.size(32.dp)) { Icon(icon, label, Modifier.size(18.dp)) }
    }
}

private const val SAVE_DELAY_MS = 500L
