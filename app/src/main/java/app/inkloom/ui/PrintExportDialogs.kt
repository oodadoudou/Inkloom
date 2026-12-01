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
import app.inkloom.document.MonochromeOptions
import app.inkloom.document.PageBatchExport
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.PdfExportOptions
import app.inkloom.document.PrintResolution
import app.inkloom.document.RasterFileFormat
import app.inkloom.document.RasterFormatService
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** Color, grayscale or black-and-white output, as one segmented row. */
@Composable
internal fun ExportColorModeRow(mode: ExportColorMode, language: UiLanguage, onMode: (ExportColorMode) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioSegmented(listOf(tr("Color", "彩色"), tr("Grayscale", "灰度"), tr("Monochrome", "黑白")), mode.ordinal,
        { onMode(ExportColorMode.entries[it]) }, label = tr("Output", "输出"))
}

/** Monochrome: halftone screen for shades, or a threshold when the tone is off. */
@Composable
internal fun MonochromeRows(mono: MonochromeOptions, language: UiLanguage, onMono: (MonochromeOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val choices = MonochromeOptions.TONE_CHOICES
    PropertyChoice(tr("Tone", "网点"), choices.map { lines -> lines?.let { "$it lpi" } ?: tr("Off", "关") },
        choices.indexOf(mono.toneLines).coerceAtLeast(0), { onMono(mono.copy(toneLines = choices[it])) })
    if (mono.toneLines == null) PropertyBar(tr("Threshold", "阈值"), mono.threshold.toFloat(), 1f..255f,
        onValue = { onMono(mono.copy(threshold = it.roundToInt().coerceIn(1, 255))) }, onFinished = {},
        format = { "${it.roundToInt()}" }, step = 1f, parse = { it.trim().toFloatOrNull() })
}

/** Output colour, monochrome settings and, for Photoshop files, 16 bits per channel. */
@Composable
internal fun ExportColorSection(format: RasterFileFormat?, mode: ExportColorMode, mono: MonochromeOptions, deep: Boolean, language: UiLanguage,
                                onMode: (ExportColorMode) -> Unit, onMono: (MonochromeOptions) -> Unit, onDeep: (Boolean) -> Unit) {
    if (format != null && format !in RasterFormatService.COLOR_MODE_FORMATS) return
    ExportColorModeRow(mode, language, onMode)
    if (mode == ExportColorMode.MONOCHROME) MonochromeRows(mono, language, onMono)
    else if (format in RasterFormatService.PSD_FORMATS) PropertySwitch(language.text("16-bit", "16 位"), deep, onDeep)
}

/** PDF resolution and output colour before the file is chosen. */
@Composable
internal fun PdfExportDialog(language: UiLanguage, onDismiss: () -> Unit, onExport: (PdfExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var dpi by remember { mutableStateOf(PrintResolution.DEFAULT_DPI) }
    var colorMode by remember { mutableStateOf(ExportColorMode.COLOR) }
    var mono by remember { mutableStateOf(MonochromeOptions()) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export PDF", "导出 PDF")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            StudioSegmented(PrintResolution.CHOICES.map { "$it" }, PrintResolution.CHOICES.indexOf(dpi),
                { dpi = PrintResolution.CHOICES[it] }, label = "DPI")
            ExportColorSection(null, colorMode, mono, false, language, { colorMode = it }, { mono = it }, {})
        }
    }, confirmButton = { TextButton({ onExport(PdfExportOptions(dpi, colorMode, mono)) }) { Text(tr("Export", "导出")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** Every page as images in one zip: format, output colour, paper, and whether spreads split in two. */
@Composable
internal fun PageBatchExportDialog(language: UiLanguage, onDismiss: () -> Unit, hasSpreads: Boolean = false, comic: Boolean = false,
    onExport: (PageRasterExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var format by remember { mutableStateOf(RasterFileFormat.PNG) }
    var splitSpreads by remember { mutableStateOf(true) }
    var colorMode by remember { mutableStateOf(ExportColorMode.COLOR) }
    var mono by remember { mutableStateOf(MonochromeOptions()) }
    var deep by remember { mutableStateOf(false) }
    var background by remember { mutableStateOf(true) }
    var marks by remember { mutableStateOf(app.inkloom.document.ComicMarks.NONE) }
    val formats = PageBatchExport.FORMATS
    val colored = format in RasterFormatService.COLOR_MODE_FORMATS
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export pages", "导出全部页面")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PropertyChoice(tr("Format", "格式"), formats.map { it.label }, formats.indexOf(format), { format = formats[it] })
            ExportColorSection(format, colorMode, mono, deep, language, { colorMode = it }, { mono = it }, { deep = it })
            StudioCheckRow(tr("Include paper", "包含纸张背景"), background || format == RasterFileFormat.JPEG, { background = it },
                enabled = format != RasterFileFormat.JPEG)
            if (hasSpreads) StudioCheckRow(tr("Split spreads", "拆分跨页"), splitSpreads, { splitSpreads = it })
            if (comic) ComicExportMarkRows(marks) { marks = it }
        }
    }, confirmButton = { TextButton({
        onExport(PageRasterExportOptions(includeBackground = background, format = format,
            colorMode = if (colored) colorMode else ExportColorMode.COLOR, monochrome = mono,
            deepColor = deep && format in RasterFormatService.PSD_FORMATS, splitSpreads = hasSpreads && splitSpreads,
            comicMarks = if (comic) marks else app.inkloom.document.ComicMarks.NONE))
    }) { Text(tr("Export", "导出")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
