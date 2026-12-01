package app.inkloom.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.AnimationColorMode
import app.inkloom.document.AnimationEdits
import app.inkloom.document.AnimationFolder
import app.inkloom.document.AnimationLightTable
import app.inkloom.document.InkPage
import app.inkloom.document.LightTable
import app.inkloom.document.LightTableLayer

/**
 * CSP's Animation cels palette, inside the timeline: Enable light table, the cel-specific light table
 * of the cel being drawn and the general one (each shown or hidden), registering the selected layer
 * or a file, deregistering, and for the chosen light table layer its position, angle, scale, flips,
 * opacity (that layer, or All) and colour mode. A light table layer changes only how it shows.
 */
@Composable
internal fun AnimationLightTableSection(page: InkPage, folderId: String, animation: AnimationFolder, selectedLayerId: String?,
                                        tr: (String, String) -> String, onEdit: TimelineEdit) {
    val table = animation.lightTable
    val cel = animation.current
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var opacityForAll by rememberSaveable { mutableStateOf(false) }
    fun change(edit: (LightTable) -> LightTable) = onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(lightTable = edit(it.lightTable)) } }
    val context = LocalContext.current
    var fileTarget by remember { mutableStateOf<String?>(null) }
    var fileGeneral by remember { mutableStateOf(false) }
    // CSP keeps only where a registered file is; Inkloom keeps the permission to read it there.
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: tr("Image", "图片")
        onEdit { AnimationLightTable.registerFile(it, folderId, if (fileGeneral) null else fileTarget, uri.toString(), name) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StudioCheckRow(tr("Light table", "透写台"), table.shown, { on -> change { it.copy(shown = on) } }, Modifier.weight(1f))
    }
    if (!table.shown) return
    fun entries(general: Boolean) = if (general) table.generalLayers else cel?.let { table.perCel[it] }.orEmpty()
    @Composable fun list(general: Boolean) {
        val shown = if (general) table.showGeneral else table.showCelSpecific
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val title = if (general) tr("General light table", "通用透写台")
                else tr("Cel-specific light table", "赛璐专用透写台") + (cel?.let { id -> page.layers.firstOrNull { it.id == id }?.name }?.let { " · $it" } ?: "")
            StudioCheckRow(title, shown, { on -> change { if (general) it.copy(showGeneral = on) else it.copy(showCelSpecific = on) } }, Modifier.weight(1f))
            var adding by remember { mutableStateOf(false) }
            Box {
                TimelineIconButton(InkloomIcons.Plus, tr("Register", "登记"), general || cel != null) { adding = true }
                DropdownMenu(adding, { adding = false }, shape = RoundedCornerShape(10.dp)) {
                    val target = if (general) null else cel
                    if (selectedLayerId != null && selectedLayerId != cel) StudioMenuItem(text = { Text(tr("Register selected layer", "登记所选图层")) },
                        onClick = { adding = false; onEdit { AnimationLightTable.register(it, folderId, target, listOf(selectedLayerId)) } })
                    StudioMenuItem(text = { Text(tr("Select and register file…", "选择并登记文件…")) },
                        onClick = { adding = false; fileTarget = cel; fileGeneral = general; filePicker.launch(arrayOf("image/*")) })
                }
            }
        }
        entries(general).forEach { entry ->
            val name = entry.layerId?.let { id -> page.layers.firstOrNull { it.id == id }?.name } ?: entry.name
            val selected = entry.id == chosen
            Row(Modifier.fillMaxWidth().background(if (selected) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surface,
                RoundedCornerShape(8.dp)).clickable { chosen = if (selected) null else entry.id }.padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), fontSize = 13.sp, maxLines = 1)
                TimelineIconButton(InkloomIcons.Close, tr("Deregister $name from light table", "从透写台取消登记 $name"), true) {
                    onEdit { AnimationLightTable.deregister(it, folderId, entry.id) }
                }
            }
        }
    }
    list(general = false)
    list(general = true)
    val selected = (entries(false) + entries(true)).firstOrNull { it.id == chosen }
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        fun entryChange(edit: (LightTableLayer) -> LightTableLayer) = selected?.let { s -> onEdit { AnimationLightTable.change(it, folderId, s.id, edit) } }
        TimelineIconButton(InkloomIcons.Reset, tr("Reset position of layers on light table", "重置透写台图层位置"), selected != null) { entryChange { it.reset() } }
        TimelineIconButton(InkloomIcons.Flip, tr("Reverse layers horizontally on light table", "左右翻转透写台图层"), selected != null) {
            entryChange { it.copy(flipHorizontal = !it.flipHorizontal) } }
        TimelineIconButton(InkloomIcons.FlipVertical, tr("Reverse layers vertically on light table", "上下翻转透写台图层"), selected != null) {
            entryChange { it.copy(flipVertical = !it.flipVertical) } }
        TimelineIconButton(InkloomIcons.Trash, tr("Deregister all images from light table", "从透写台取消登记所有图像"),
            table.generalLayers.isNotEmpty() || cel?.let { table.perCel[it] }.orEmpty().isNotEmpty()) {
            chosen = null; onEdit { AnimationLightTable.deregisterAll(it, folderId, cel) }
        }
    }
    // Switch opacity target between All or Individual.
    StudioSegmented(listOf(tr("Individual", "单独"), tr("All", "全部")), if (opacityForAll) 1 else 0, { opacityForAll = it == 1 },
        label = tr("Opacity", "不透明度"))
    val opacity = if (opacityForAll || selected == null) table.opacity else selected.opacity
    StudioSliderRow(tr("Opacity", "不透明度"), opacity * 100f, LightTable.MIN_OPACITY * 100f..100f, { v ->
        if (opacityForAll || selected == null) onEdit { AnimationLightTable.setAllOpacity(it, folderId, v / 100f) }
        else onEdit { AnimationLightTable.change(it, folderId, selected.id) { e -> e.copy(opacity = v / 100f) } }
    }, unit = "%", decimals = 0, sliderDescription = tr("Light table opacity", "透写台不透明度"))
    if (selected == null) return
    fun set(edit: (LightTableLayer) -> LightTableLayer) = onEdit { AnimationLightTable.change(it, folderId, selected.id, edit) }
    StudioSegmented(listOf(tr("Color", "彩色"), tr("Half color", "半彩色"), tr("Monochrome", "单色")), selected.colorMode.ordinal,
        { set { e -> e.copy(colorMode = AnimationColorMode.entries[it]) } }, label = tr("Color mode", "颜色模式"))
    if (selected.colorMode != AnimationColorMode.COLOR) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Layer color", "图层颜色"), Modifier.weight(1f), fontSize = 13.sp)
        val label = tr("Light table layer color", "透写台图层颜色")
        Box(Modifier.semantics { contentDescription = label }) {
            BrushColorPicker(selected.colorArgb.toInt(), { argb -> set { e -> e.copy(colorArgb = argb.toLong() and 0xffffffffL) } }, square = true)
        }
    }
    // The Light table tool's settings: where the layer sits, its angle and size.
    StudioSliderRow(tr("Angle", "角度"), selected.rotation, -180f..180f, { v -> set { it.copy(rotation = v) } }, unit = "°", decimals = 0)
    StudioSliderRow(tr("Scale", "缩放"), selected.scale * 100f, 10f..400f, { v -> set { it.copy(scale = v / 100f) } }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Horizontal position", "水平位置"), selected.x * 100f, -100f..100f, { v -> set { it.copy(x = v / 100f) } }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Vertical position", "垂直位置"), selected.y * 100f, -100f..100f, { v -> set { it.copy(y = v / 100f) } }, unit = "%", decimals = 0)
}
