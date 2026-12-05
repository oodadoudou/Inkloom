package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
internal fun ExportColorModeRow(mode: ExportColorMode, mono: MonochromeOptions, language: UiLanguage, cmyk: Boolean,
    onMode: (ExportColorMode) -> Unit, onMono: (MonochromeOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    // CSP's Expression color: Duotone is Monochrome by threshold or as tone dots.
    val labels = listOf(tr("Auto detect appropriate color depth", "自动判断合适的颜色深度"), tr("Duotone (Threshold)", "黑白 (阈值)"),
        tr("Duotone (Toning)", "黑白 (网点化)"), tr("Gray", "灰度"), tr("RGB Color", "RGB 彩色")) + listOfNotNull(tr("CMYK Color", "CMYK 彩色").takeIf { cmyk })
    val selected = when (mode) {
        ExportColorMode.AUTO -> 0
        ExportColorMode.MONOCHROME -> if (mono.toneLines == null) 1 else 2
        ExportColorMode.GRAYSCALE -> 3
        ExportColorMode.COLOR -> 4
        ExportColorMode.CMYK -> if (cmyk) 5 else 4
    }
    PropertyChoice(tr("Expression color", "表现色"), labels, selected, { index ->
        when (index) {
            0 -> onMode(ExportColorMode.AUTO)
            1 -> { onMode(ExportColorMode.MONOCHROME); onMono(mono.copy(toneLines = null)) }
            2 -> { onMode(ExportColorMode.MONOCHROME); onMono(mono.copy(toneLines = mono.toneLines ?: MonochromeOptions.TONE_CHOICES.filterNotNull().first())) }
            3 -> onMode(ExportColorMode.GRAYSCALE)
            4 -> onMode(ExportColorMode.COLOR)
            else -> onMode(ExportColorMode.CMYK)
        }
    })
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
                                onMode: (ExportColorMode) -> Unit, onMono: (MonochromeOptions) -> Unit, onDeep: (Boolean) -> Unit,
                                embed: Boolean? = null, onEmbed: (Boolean) -> Unit = {}) {
    if (format != null && format !in RasterFormatService.COLOR_MODE_FORMATS) return
    ExportColorModeRow(mode, mono, language, format in ExportColorMode.CMYK_FORMATS, onMode, onMono)
    if (mode == ExportColorMode.MONOCHROME) MonochromeRows(mono, language, onMono)
    else if (format in RasterFormatService.PSD_FORMATS && mode != ExportColorMode.CMYK) PropertySwitch(language.text("16-bit", "16 位"), deep, onDeep)
    // CSP: Embed ICC profile is offered for RGB and CMYK output.
    if (embed != null && (mode == ExportColorMode.COLOR || mode == ExportColorMode.CMYK)) PropertySwitch(language.text("Embed ICC profile", "嵌入 ICC 配置文件"), embed, onEmbed)
}

/** PDF resolution and output colour before the file is chosen. */
@Composable
internal fun PdfExportDialog(language: UiLanguage, onDismiss: () -> Unit, comic: Boolean = false, hasCovers: Boolean = false,
    onExport: (PdfExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var dpi by remember { mutableStateOf(PrintResolution.DEFAULT_DPI) }
    var colorMode by remember { mutableStateOf(ExportColorMode.COLOR) }
    var mono by remember { mutableStateOf(MonochromeOptions()) }
    var layout by remember { mutableStateOf(app.inkloom.document.PdfPageLayout.SINGLE_PAGE) }
    var compression by remember { mutableStateOf(app.inkloom.document.PdfCompression.ZIP) }
    var output by remember { mutableStateOf(app.inkloom.document.PageOutputOptions()) }
    var marks by remember { mutableStateOf(app.inkloom.document.ComicMarks.NONE) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export PDF", "导出 PDF")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            StudioSegmented(PrintResolution.CHOICES.map { "$it" }, PrintResolution.CHOICES.indexOf(dpi),
                { dpi = PrintResolution.CHOICES[it] }, label = "DPI")
            ExportColorSection(null, colorMode, mono, false, language, { colorMode = it }, { mono = it }, {})
            val layouts = app.inkloom.document.PdfPageLayout.entries
            PropertyChoice(tr("Page layout", "页面布局"), listOf(tr("Single page", "单页"), tr("Single page continuous", "单页连续"),
                tr("Two-up", "双页"), tr("Two-up continuous", "双页连续")), layouts.indexOf(layout), { layout = layouts[it] })
            val compressions = app.inkloom.document.PdfCompression.entries
            PropertyChoice(tr("Compression", "压缩"), listOf("ZIP", tr("JPEG (Highest)", "JPEG（最高）"), tr("JPEG (High)", "JPEG（高）"),
                tr("JPEG (Medium)", "JPEG（中）"), tr("JPEG (Low)", "JPEG（低）")), compressions.indexOf(compression), { compression = compressions[it] })
            PageOutputRows(output, comic, hasCovers, withPrefix = false, language) { output = it }
            if (comic) ExportRangeRow(output.crop) { output = output.copy(crop = it) }
            if (comic) ComicExportMarkRows(marks) { marks = it }
        }
    }, confirmButton = { TextButton({ onExport(PdfExportOptions(dpi, colorMode, mono, layout, compression, output, marks)) }) { Text(tr("Export", "导出")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** Every page as images in one zip: format, output colour, paper, and whether spreads split in two. */
@Composable
internal fun PageBatchExportDialog(language: UiLanguage, onDismiss: () -> Unit, hasSpreads: Boolean = false, comic: Boolean = false,
    hasCovers: Boolean = false, onExport: (PageRasterExportOptions) -> Unit) {
    var output by remember { mutableStateOf(app.inkloom.document.PageOutputOptions()) }
    var drafts by remember { mutableStateOf(false) }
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
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PropertyChoice(tr("Format", "格式"), formats.map { it.label }, formats.indexOf(format), { format = formats[it] })
            ExportColorSection(format, colorMode, mono, deep, language, { colorMode = it }, { mono = it }, { deep = it })
            StudioCheckRow(tr("Include paper", "包含纸张背景"), background || format == RasterFileFormat.JPEG, { background = it },
                enabled = format != RasterFileFormat.JPEG)
            if (hasSpreads) StudioCheckRow(tr("Split spreads", "拆分跨页"), splitSpreads, { splitSpreads = it })
            PageOutputRows(output, comic, hasCovers, withPrefix = true, language) { output = it }
            StudioCheckRow(tr("Drafts", "草稿"), drafts, { drafts = it })
            if (comic) ExportRangeRow(output.crop) { output = output.copy(crop = it) }
            if (comic) ComicExportMarkRows(marks) { marks = it }
        }
    }, confirmButton = { TextButton({
        onExport(PageRasterExportOptions(includeBackground = background, format = format,
            colorMode = if (colored) colorMode else ExportColorMode.COLOR, monochrome = mono,
            deepColor = deep && format in RasterFormatService.PSD_FORMATS, splitSpreads = hasSpreads && splitSpreads,
            comicMarks = if (comic) marks else app.inkloom.document.ComicMarks.NONE, pageOutput = output,
            includeDraftLayers = drafts && format !in RasterFormatService.DRAFT_KEEPING_FORMATS))
    }) { Text(tr("Export", "导出")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/**
 * CSP's Batch export Page range and file name prefix, and the Output image items: text, story
 * information and folio (story information and folio on comic files only).
 */
@Composable
internal fun PageOutputRows(output: app.inkloom.document.PageOutputOptions, comic: Boolean, hasCovers: Boolean, withPrefix: Boolean,
    language: UiLanguage, onChange: (app.inkloom.document.PageOutputOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    if (hasCovers) {
        val ranges = app.inkloom.document.PageRange.entries
        PropertyChoice(tr("Page range", "页面范围"), listOf(tr("All", "全部"), tr("Only cover page", "仅封面"), tr("Only body pages", "仅正文页")),
            ranges.indexOf(output.range), { onChange(output.copy(range = ranges[it])) })
    }
    if (withPrefix) StudioOutlinedTextField(output.prefix, { onChange(output.copy(prefix = it.take(40))) }, androidx.compose.ui.Modifier.fillMaxWidth(),
        singleLine = true, label = { Text(tr("File prefix", "文件名前缀")) })
    StudioCheckRow(tr("Text", "文字"), output.text, { onChange(output.copy(text = it)) })
    if (comic) {
        StudioCheckRow(tr("Story information", "作品信息"), output.storyInformation, { onChange(output.copy(storyInformation = it)) })
        StudioCheckRow(tr("Folio", "页码"), output.folio, { onChange(output.copy(folio = it)) })
    }
}
