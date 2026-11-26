package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.inkloom.document.ExportColorMode
import app.inkloom.document.PageBatchExport
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.PdfExportOptions
import app.inkloom.document.PrintResolution
import app.inkloom.document.RasterFileFormat
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Color, grayscale or black-and-white output, as one segmented row. */
@Composable
internal fun ExportColorModeRow(mode: ExportColorMode, language: UiLanguage, onMode: (ExportColorMode) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioSegmented(listOf(tr("Color", "彩色"), tr("Grayscale", "灰度"), tr("Monochrome", "黑白")), mode.ordinal,
        { onMode(ExportColorMode.entries[it]) }, label = tr("Output", "输出"))
}

/** PDF resolution before the file is chosen. */
@Composable
internal fun PdfExportDialog(language: UiLanguage, onDismiss: () -> Unit, onExport: (PdfExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var dpi by remember { mutableStateOf(PrintResolution.DEFAULT_DPI) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export PDF", "导出 PDF")) }, text = {
        StudioSegmented(PrintResolution.CHOICES.map { "$it" }, PrintResolution.CHOICES.indexOf(dpi),
            { dpi = PrintResolution.CHOICES[it] }, label = "DPI")
    }, confirmButton = { TextButton({ onExport(PdfExportOptions(dpi)) }) { Text(tr("Export", "导出")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** Every page as images in one zip: format, output colour, paper, and whether spreads split in two. */
@Composable
internal fun PageBatchExportDialog(language: UiLanguage, onDismiss: () -> Unit, hasSpreads: Boolean = false, onExport: (PageRasterExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var format by remember { mutableStateOf(RasterFileFormat.PNG) }
    var splitSpreads by remember { mutableStateOf(true) }
    var colorMode by remember { mutableStateOf(ExportColorMode.COLOR) }
    var background by remember { mutableStateOf(true) }
    val formats = PageBatchExport.FORMATS
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export pages", "导出全部页面")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioSegmented(formats.map { it.label }, formats.indexOf(format), { format = formats[it] }, label = tr("Format", "格式"))
            if (format != RasterFileFormat.CMYK_TIFF) ExportColorModeRow(colorMode, language) { colorMode = it }
            StudioCheckRow(tr("Include paper", "包含纸张背景"), background || format == RasterFileFormat.JPEG, { background = it },
                enabled = format != RasterFileFormat.JPEG)
            if (hasSpreads) StudioCheckRow(tr("Split spreads", "拆分跨页"), splitSpreads, { splitSpreads = it })
        }
    }, confirmButton = { TextButton({
        onExport(PageRasterExportOptions(includeBackground = background, format = format,
            colorMode = if (format == RasterFileFormat.CMYK_TIFF) ExportColorMode.COLOR else colorMode, splitSpreads = hasSpreads && splitSpreads))
    }) { Text(tr("Export", "导出")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
