package app.inkloom.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkloom.document.MaterialKind
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * CSP's Item Bank, as far as it is local: the registered sub tools, colour sets, gradient sets,
 * auto action sets and workspaces, each brought back into its palette with a tap. CLIP STUDIO
 * ASSETS downloads and account items are not part of it.
 */
@Composable
internal fun ItemBankDialog(controller: MaterialLibraryController, hooks: MaterialPayloadHooks, language: UiLanguage, onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun tr(en: String, zh: String) = language.text(en, zh)
    val shelf by controller.shelf.collectAsState()
    val kinds = ITEM_KINDS
    val labels = listOf(tr("All", "全部"), tr("Sub tools", "辅助工具"), tr("Color sets", "颜色组"), tr("Gradient sets", "渐变组"),
        tr("Auto actions", "自动动作"), tr("Workspaces", "工作区"))
    var filter by remember { mutableIntStateOf(0) }
    val items = shelf.materials.filter { it.kind.isPayload && (filter == 0 || it.kind == kinds[filter - 1]) }
        .sortedWith(compareByDescending<app.inkloom.document.Material> { it.favorite }.thenByDescending { it.uses }.thenBy { it.name })
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Item Bank", "素材库")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            PropertyChoice(tr("Kind", "种类"), labels, filter, { filter = it })
            if (items.isEmpty()) Text(tr("No items", "没有项目"), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(items, key = { it.id }) { material ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable {
                        controller.recordUse(material.id)
                        val message = runCatching { MaterialPayloads.restore(material, hooks) }
                            .fold({ tr("Added \"${material.name}\"", "已添加“${material.name}”") }, { it.message ?: tr("The item could not be used", "无法使用此项目") })
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(kindIcon(material.kind), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(material.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Close", "关闭")) } })
}

private val ITEM_KINDS = listOf(MaterialKind.SUB_TOOL, MaterialKind.COLOR_SET, MaterialKind.GRADIENT_SET, MaterialKind.AUTO_ACTION_SET, MaterialKind.WORKSPACE)
