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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.EpubExportOptions
import app.inkloom.document.ExportColorMode
import app.inkloom.document.InkDocument
import app.inkloom.document.MonochromeOptions
import app.inkloom.document.RasterFileFormat
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Title, author, Kindle, page images and output colour of an EPUB, before the file is chosen. */
@Composable
internal fun EpubExportDialog(document: InkDocument, language: UiLanguage, onDismiss: () -> Unit, onExport: (EpubExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var title by remember(document.id) { mutableStateOf(document.title) }
    var author by remember(document.id) { mutableStateOf("") }
    var kindle by remember(document.id) { mutableStateOf(false) }
    var format by remember(document.id) { mutableStateOf(RasterFileFormat.JPEG) }
    var height by remember(document.id) { mutableStateOf<Int?>(EpubExportOptions.DEFAULT_HEIGHT) }
    var colorMode by remember(document.id) { mutableStateOf(ExportColorMode.COLOR) }
    var mono by remember(document.id) { mutableStateOf(MonochromeOptions()) }
    var split by remember(document.id) { mutableStateOf(true) }
    val formats = EpubExportOptions.FORMATS
    val heights = EpubExportOptions.HEIGHTS
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export EPUB", "导出 EPUB")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            StudioOutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(tr("Title", "标题")) },
                singleLine = true, isError = title.isBlank(), inlineLabelWidth = 72.dp)
            StudioOutlinedTextField(author, { author = it.take(200) }, Modifier.fillMaxWidth(), label = { Text(tr("Author", "作者")) },
                singleLine = true, inlineLabelWidth = 72.dp)
            PropertySwitch("Kindle", kindle, { kindle = it })
            PropertyChoice(tr("Format", "格式"), formats.map { it.label }, formats.indexOf(format), { format = formats[it] })
            PropertyChoice(tr("Height", "高度"), heights.map { it?.let { px -> "$px px" } ?: tr("Original", "原始") },
                heights.indexOf(height), { height = heights[it] })
            ExportColorSection(format, colorMode, mono, false, language, { colorMode = it }, { mono = it }, {})
            if (document.pages.any { it.spread }) PropertySwitch(tr("Split spreads", "拆分跨页"), split, { split = it })
        }
    }, confirmButton = {
        TextButton({
            onExport(EpubExportOptions(title.trim(), author.trim(), kindle, format, height, colorMode = colorMode, monochrome = mono,
                splitSpreads = split, language = if (language == UiLanguage.SIMPLIFIED_CHINESE) "zh" else "en"))
        }, enabled = title.isNotBlank()) { Text(tr("Export", "导出")) }
    }, dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}
