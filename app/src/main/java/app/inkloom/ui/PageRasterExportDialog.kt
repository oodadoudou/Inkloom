package app.inkloom.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.inkloom.document.*
import app.inkloom.settings.AppSettings
import app.inkloom.settings.ExportSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * CSP's File > Export (Single Layer) settings: preset, format, quality with the resulting file
 * size, output size as a scale, pixels or a resolution, colour, paper and drafts. The last
 * settings come back next time; a set can be saved as a named preset.
 */
@Composable
internal fun PageRasterExportDialog(page: InkPage, language: UiLanguage, settings: AppSettings, onSettingsChange: (AppSettings) -> Unit,
    onDismiss: () -> Unit, onExport: (PageRasterExportOptions) -> Unit, sharing: Boolean = false, comic: Boolean = false) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val pageWidth = PageCropTransform.visibleWidth(page); val pageHeight = PageCropTransform.visibleHeight(page)
    val presets = settings.exportPresets
    var current by remember { mutableStateOf(presets.last) }
    var presetName by remember { mutableStateOf("") }
    var formatMenu by remember { mutableStateOf(false) }
    var tileSize by remember { mutableStateOf(16) }
    var mono by remember { mutableStateOf(MonochromeOptions()) }
    var deep by remember { mutableStateOf(false) }
    var embed by remember { mutableStateOf(true) }
    var marks by remember { mutableStateOf(ComicMarks.NONE) }
    var range by remember { mutableStateOf(ExportRange.PAGE) }
    var pixelWidth by remember { mutableStateOf((pageWidth.toInt() * if (page.pixelArt && page.pixelAspect >= 2f) 2 else 1)) }
    var pixelHeight by remember { mutableStateOf((pageHeight.toInt() * if (page.pixelArt && page.pixelAspect <= .5f) 2 else 1)) }
    val formats = RasterFileFormat.entries.filter { page.pixelArt || (it != RasterFileFormat.ASEPRITE && it != RasterFileFormat.TILED) }
    val format = formats.firstOrNull { it.name == current.format } ?: RasterFileFormat.PNG
    val colorMode = ExportColorMode.entries.firstOrNull { it.name == current.colorMode } ?: ExportColorMode.COLOR
    val pageDpi = page.dpi.takeIf { it.isFinite() && it > 0f } ?: 72f
    val size = if (page.pixelArt) pixelWidth to pixelHeight else ExportSizing.pixels(current.sizeMode, pageWidth, pageHeight, pageDpi,
        current.scale, current.width.takeIf { it > 0 } ?: pageWidth.toInt(), current.height.takeIf { it > 0 } ?: pageHeight.toInt(),
        current.dpi.takeIf { it > 0f } ?: pageDpi)
    fun options(): PageRasterExportOptions? = size?.let { (w, h) ->
        PageRasterExportOptions(w, h, current.includeBackground, format, quality = current.quality,
            includeDraftLayers = current.includeDrafts && format !in RasterFormatService.DRAFT_KEEPING_FORMATS, tileSize = tileSize,
            colorMode = if (format in RasterFormatService.COLOR_MODE_FORMATS) colorMode else ExportColorMode.COLOR, monochrome = mono,
            deepColor = deep && format in RasterFormatService.PSD_FORMATS,
            dpi = if (!page.pixelArt && current.sizeMode == ExportSizeMode.DPI) current.dpi.takeIf { it > 0f } else null,
            comicMarks = if (comic) marks else ComicMarks.NONE, embedProfile = embed, exportRange = if (comic) range else ExportRange.PAGE)
    }
    val bytes = exportedBytes(page, options()?.takeIf { format in RasterFormatService.QUALITY_FORMATS })
    StudioDialog(onDismissRequest = onDismiss, title = { Text(if (sharing) tr("Share page", "分享页面") else tr("Export page", "导出页面")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ExportPreviewImage(page, options(), size, tr("Preview", "预览"))
            ExportPresetRow(settings, current, presetName, language, { presetName = it }, { current = it }, onSettingsChange)
            StudioDropdownField(format.label, formatMenu, { formatMenu = it }, label = tr("Format", "格式")) {
                formats.forEach { next -> StudioMenuItem(text = { Text(next.label) }, onClick = { current = current.copy(format = next.name); formatMenu = false }) }
            }
            if (format in RasterFormatService.QUALITY_FORMATS) {
                StudioSliderRow(tr("Quality", "品质"), current.quality.toFloat(), 1f..100f, { current = current.copy(quality = it.toInt()) })
                Text(bytes?.let(::fileSize) ?: "…", Modifier.align(Alignment.End), color = app.inkloom.ui.theme.MutedInk, fontSize = 12.sp)
            }
            // Pixel art exports at whole multiples of its size, so every pixel stays a square.
            if (page.pixelArt) PixelScaleRow(page, pixelWidth, { w, h -> pixelWidth = w; pixelHeight = h })
            else ExportSizeRows(current, pageWidth, pageHeight, pageDpi, language) { current = it }
            if (!page.pixelArt) Text(size?.let { "${it.first} × ${it.second} px" } ?: "1–${ExportSizing.MAX_SIDE} px",
                color = app.inkloom.ui.theme.MutedInk, fontSize = 12.sp)
            if (format == RasterFileFormat.TILED) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Tile", "图块"), fontSize = 12.sp)
                listOf(8, 16, 32).forEach { tile -> StudioFilterChip(tileSize == tile, { tileSize = tile }, label = { Text("$tile px") }) }
            }
            ExportColorSection(format, colorMode, mono, deep, language, { current = current.copy(colorMode = it.name) }, { mono = it }, { deep = it },
                embed.takeIf { format in RasterFormatService.PROFILE_FORMATS }, { embed = it })
            Row { StudioCheckbox(current.includeBackground, { current = current.copy(includeBackground = it) }, enabled = format !in RasterFormatService.OPAQUE_FORMATS)
                Text(tr("Include paper", "包含纸张背景")) }
            if (comic) ExportRangeRow(range) { range = it }
            if (comic) ComicExportMarkRows(marks) { marks = it }
            // Layered PNG keeps draft layers with their flags; other formats ask.
            if (page.layers.any { it.draft } && format !in RasterFormatService.DRAFT_KEEPING_FORMATS) {
                Row(Modifier.toggleable(current.includeDrafts, role = Role.Checkbox) { current = current.copy(includeDrafts = it) }, verticalAlignment = Alignment.CenterVertically) {
                    StudioCheckbox(current.includeDrafts, onCheckedChange = null); Text(tr("Include draft layers", "包含草稿图层"))
                }
            }
        }
    }, confirmButton = { TextButton(enabled = size != null, onClick = {
        val chosen = options() ?: return@TextButton
        onSettingsChange(settings.copy(exportPresets = settings.exportPresets.copy(last = current.normalized())))
        onExport(chosen)
    }) { Text(if (sharing) tr("Share", "分享") else tr("Export", "导出")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** The bytes [options] would write for [page], measured off the main thread after edits settle; null while unknown. */
@Composable
private fun exportedBytes(page: InkPage, options: PageRasterExportOptions?): Long? {
    val context = LocalContext.current
    val model: InkloomViewModel = viewModel()
    var bytes by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(page.id, options) {
        bytes = null
        if (options == null) return@LaunchedEffect
        delay(ESTIMATE_DELAY_MS)
        bytes = withContext(Dispatchers.IO) { runCatching { RasterFormatService(context, model.assets).exportedSize(page, options) }.getOrNull() }
    }
    return bytes
}

private fun fileSize(bytes: Long): String = when {
    bytes >= 1_048_576L -> String.format(Locale.ROOT, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun ExportPresetRow(settings: AppSettings, current: ExportSettings, name: String, language: UiLanguage,
                            onName: (String) -> Unit, onChoose: (ExportSettings) -> Unit, onSettingsChange: (AppSettings) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val presets = settings.exportPresets
    var menu by remember { mutableStateOf(false) }
    val chosen = presets.presets.firstOrNull { it.settings == current.normalized() }
    StudioDropdownField(chosen?.name ?: tr("Custom", "自定义"), menu, { menu = it }, label = tr("Preset", "预设")) {
        presets.presets.forEach { preset -> StudioMenuItem(text = { Text(preset.name) }, onClick = { onChoose(preset.settings); onName(preset.name); menu = false }) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StudioOutlinedTextField(name, { onName(it.take(app.inkloom.settings.ExportPresets.MAX_NAME)) }, Modifier.weight(1f), singleLine = true,
            label = { Text(tr("Name", "名称")) })
        IconButton(enabled = name.isNotBlank(), onClick = { onSettingsChange(settings.copy(exportPresets = presets.saved(name, current))) }) {
            Icon(InkloomIcons.Save, tr("Save preset", "保存预设"), Modifier.size(18.dp))
        }
        if (chosen != null) IconButton(onClick = { onSettingsChange(settings.copy(exportPresets = presets.removed(chosen.name))); onName("") }) {
            Icon(InkloomIcons.Trash, tr("Delete preset", "删除预设"), Modifier.size(18.dp))
        }
    }
}

/** Output size as CSP gives it: a scale of the page, pixels (proportions kept), or a resolution. */
@Composable
private fun ExportSizeRows(current: ExportSettings, pageWidth: Float, pageHeight: Float, pageDpi: Float, language: UiLanguage,
                           onChange: (ExportSettings) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val modes = ExportSizeMode.entries
    StudioSegmented(listOf(tr("Scale", "比例"), tr("Pixels", "像素"), "DPI"), modes.indexOf(current.sizeMode),
        { onChange(current.copy(sizeMode = modes[it])) }, label = tr("Size", "尺寸"))
    when (current.sizeMode) {
        ExportSizeMode.SCALE -> NumberField(tr("Scale", "比例"), trim(current.scale), "%") { onChange(current.copy(scale = it)) }
        ExportSizeMode.PIXELS -> {
            val width = current.width.takeIf { it > 0 } ?: pageWidth.toInt(); val height = current.height.takeIf { it > 0 } ?: pageHeight.toInt()
            NumberField(tr("Width", "宽度"), width.toString(), "px") {
                val w = it.toInt(); onChange(current.copy(width = w, height = ExportSizing.matching(w, pageWidth, pageHeight)))
            }
            NumberField(tr("Height", "高度"), height.toString(), "px") {
                val h = it.toInt(); onChange(current.copy(height = h, width = ExportSizing.matching(h, pageHeight, pageWidth)))
            }
        }
        ExportSizeMode.DPI -> NumberField("DPI", trim(current.dpi.takeIf { it > 0f } ?: pageDpi), "dpi") { onChange(current.copy(dpi = it)) }
    }
}

/** A bordered number field that reports finite values only. */
@Composable
private fun NumberField(label: String, value: String, unit: String, onValue: (Float) -> Unit) {
    var text by remember(label, value) { mutableStateOf(value) }
    StudioOutlinedTextField(text, { next ->
        text = next.filter { it.isDigit() || it == '.' }.take(7)
        text.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }?.let(onValue)
    }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) }, suffix = { Text(unit) }, inlineLabelWidth = 96.dp)
}

private fun trim(value: Float): String = if (value % 1f == 0f) value.toInt().toString() else String.format(Locale.ROOT, "%.1f", value)

/** Pixel art's whole-number scales; wide or tall pixels stretch one side by two. */
@Composable
private fun PixelScaleRow(page: InkPage, width: Int, onSize: (Int, Int) -> Unit) {
    val baseWidth = PageCropTransform.visibleWidth(page).toInt().coerceAtLeast(1)
    val baseHeight = PageCropTransform.visibleHeight(page).toInt().coerceAtLeast(1)
    val ax = if (page.pixelAspect >= 2f) 2 else 1; val ay = if (page.pixelAspect <= .5f) 2 else 1
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        PixelExportScales.filter { maxOf(baseWidth * ax, baseHeight * ay) * it <= 8192 }.forEach { scale ->
            StudioFilterChip(width == baseWidth * scale * ax, { onSize(baseWidth * scale * ax, baseHeight * scale * ay) }, label = { Text("${scale}×") })
        }
        Text("$width × ${baseHeight * ay * (width / (baseWidth * ax).coerceAtLeast(1))} px", color = app.inkloom.ui.theme.MutedInk, fontSize = 12.sp)
    }
}

private const val ESTIMATE_DELAY_MS = 400L

/** The scales a pixel-art page exports at. */
internal val PixelExportScales = listOf(1, 2, 4, 8, 16)
