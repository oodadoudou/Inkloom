package app.inkloom.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.inkloom.document.*
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

@Composable
internal fun PageRasterExportDialog(page: InkPage, language: UiLanguage, onDismiss: () -> Unit,
    onExport: (PageRasterExportOptions) -> Unit, sharing: Boolean = false) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var width by remember { mutableStateOf((PageCropTransform.visibleWidth(page).toInt() * if (page.pixelArt && page.pixelAspect >= 2f) 2 else 1).toString()) }
    var height by remember { mutableStateOf((PageCropTransform.visibleHeight(page).toInt() * if (page.pixelArt && page.pixelAspect <= .5f) 2 else 1).toString()) }
    var background by remember { mutableStateOf(true) }
    var drafts by remember { mutableStateOf(false) }
    var format by remember { mutableStateOf(RasterFileFormat.PNG) }
    var formatMenu by remember { mutableStateOf(false) }
    var tileSize by remember { mutableStateOf(16) }
    var colorMode by remember { mutableStateOf(ExportColorMode.COLOR) }
    var mono by remember { mutableStateOf(MonochromeOptions()) }
    var deep by remember { mutableStateOf(false) }
    val w =width.toIntOrNull(); val h = height.toIntOrNull()
    StudioDialog(onDismissRequest = onDismiss, title = { Text(if (sharing) tr("Share page", "分享页面") else tr("Export page", "导出页面")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Pixel art exports at whole multiples of its size, so every pixel stays a square.
            if (page.pixelArt) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val baseWidth = PageCropTransform.visibleWidth(page).toInt().coerceAtLeast(1)
                val baseHeight = PageCropTransform.visibleHeight(page).toInt().coerceAtLeast(1)
                // Wide or tall pixels stretch one side by two.
                val ax = if (page.pixelAspect >= 2f) 2 else 1; val ay = if (page.pixelAspect <= .5f) 2 else 1
                PixelExportScales.filter { maxOf(baseWidth * ax, baseHeight * ay) * it <= 8192 }.forEach { scale ->
                    StudioFilterChip(w == baseWidth * scale * ax, { width = (baseWidth * scale * ax).toString(); height = (baseHeight * scale * ay).toString() },
                        label = { Text("${scale}×") })
                }
                Text("${w ?: 0} × ${h ?: 0} px", color = app.inkloom.ui.theme.MutedInk, fontSize = 12.sp)
            } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioOutlinedTextField(width, { width = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), label = { Text(tr("Width (px)", "宽度（px）")) })
                StudioOutlinedTextField(height, { height = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f), label = { Text(tr("Height (px)", "高度（px）")) })
            }
            Box {
                TextButton({ formatMenu = true }) { Text(format.label) }
                DropdownMenu(formatMenu, { formatMenu = false }) { RasterFileFormat.entries.filter { page.pixelArt || (it != RasterFileFormat.ASEPRITE && it != RasterFileFormat.TILED) }.forEach { next ->
                    StudioMenuItem(text = { Text(next.label) }, onClick = { format = next; formatMenu = false })
                } }
            }
            if (format == RasterFileFormat.TILED) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Tile", "图块"), fontSize = 12.sp)
                listOf(8, 16, 32).forEach { size -> StudioFilterChip(tileSize == size, { tileSize = size }, label = { Text("$size px") }) }
            }
            ExportColorSection(format, colorMode, mono, deep, language, { colorMode = it }, { mono = it }, { deep = it })
            Row { StudioCheckbox(background, { background = it }, enabled = format != RasterFileFormat.JPEG); Text(tr("Include paper", "包含纸张背景")) }
            // Layered PNG keeps draft layers with their flags; other formats ask.
            if (page.layers.any { it.draft } && format !in RasterFormatService.DRAFT_KEEPING_FORMATS) {
                Row(Modifier.toggleable(drafts, role = Role.Checkbox) { drafts = it }, verticalAlignment = Alignment.CenterVertically) {
                    StudioCheckbox(drafts, onCheckedChange = null); Text(tr("Include draft layers", "包含草稿图层"))
                }
            }
        }
    }, confirmButton = { TextButton(enabled = w != null && h != null && w in 1..8192 && h in 1..8192,
        onClick = { if (w != null && h != null) onExport(PageRasterExportOptions(w, h, background, format, includeDraftLayers = drafts && format !in RasterFormatService.DRAFT_KEEPING_FORMATS, tileSize = tileSize,
            colorMode = if (format in RasterFormatService.COLOR_MODE_FORMATS) colorMode else ExportColorMode.COLOR, monochrome = mono,
            deepColor = deep && format in RasterFormatService.PSD_FORMATS)) }) { Text(if (sharing) tr("Share", "分享") else tr("Export", "导出")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** The scales a pixel-art page exports at. */
internal val PixelExportScales = listOf(1, 2, 4, 8, 16)
