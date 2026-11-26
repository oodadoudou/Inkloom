package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.LayerComp
import app.inkloom.document.LayerComps
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** CSP's Layer comps palette: save the layers' look, switch between looks, export one image each. */
@Composable
internal fun LayerCompsDialog(page: InkPage, onComps: (List<LayerComp>) -> Unit, onApply: (LayerComp) -> Unit, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    fun tr(en: String, zh: String) = language.text(en, zh)
    val context = LocalContext.current
    val assets = remember(context) { DocumentAssetService(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { assets.exportLayerComps(page, uri) } }
            exporting = false
            Toast.makeText(context, result.fold({ tr("Exported", "已导出") }, {
                tr("Could not export: ", "无法导出：") + (it.message ?: it.javaClass.simpleName)
            }), Toast.LENGTH_SHORT).show()
        }
    }
    fun save() {
        if (name.isBlank() || page.layerComps.size >= LayerComps.MAX_COMPS) return
        onComps(page.layerComps + LayerComps.capture(page, name)); name = ""
    }
    StudioDialog(onDismissRequest = onDismiss,
        title = { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Layer comps", "图层复合"), Modifier.weight(1f))
            IconButton(onClick = { exportPicker.launch(app.inkloom.document.ShareFileName.of(page.title, "comps.zip")) },
                enabled = page.layerComps.isNotEmpty() && !exporting) { Icon(InkloomIcons.Upload, tr("Export", "导出")) }
        } },
        text = { Column {
            Box(Modifier.fillMaxWidth().height(240.dp)) {
                if (page.layerComps.isEmpty()) Text(tr("No layer comps", "暂无图层复合"))
                else LazyColumn(Modifier.fillMaxSize()) {
                    items(page.layerComps, key = LayerComp::id) { comp ->
                        Row(Modifier.fillMaxWidth().clickable { onApply(comp) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                if (LayerComps.matches(page, comp)) Icon(InkloomIcons.Check, null, Modifier.size(16.dp))
                            }
                            Text(comp.name, Modifier.weight(1f).padding(horizontal = 8.dp))
                            IconButton(onClick = { onComps(page.layerComps.map { if (it.id == comp.id) LayerComps.capture(page, comp.name, comp.id) else it }) }) {
                                Icon(InkloomIcons.Save, tr("Update", "更新") + " " + comp.name)
                            }
                            IconButton(onClick = { onComps(page.layerComps.filterNot { it.id == comp.id }) }) {
                                Icon(InkloomIcons.Trash, tr("Delete", "删除") + " " + comp.name)
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioTextField(name, { name = it.take(48) }, tr("Name", "名称"), Modifier.weight(1f))
                IconButton(onClick = ::save, enabled = name.isNotBlank() && page.layerComps.size < LayerComps.MAX_COMPS) {
                    Icon(InkloomIcons.Plus, tr("Save layer comp", "保存图层复合"))
                }
            }
            if (exporting) { Spacer(Modifier.height(4.dp)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } })
}
