package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkDocument
import app.inkloom.document.PageCropTransform
import app.inkloom.document.WebtoonSlices
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** The strip width and slice height for a webtoon export, before the file is chosen. */
@Composable
internal fun WebtoonExportDialog(document: InkDocument, language: UiLanguage, onDismiss: () -> Unit, onExport: (width: Int, sliceHeight: Int) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val pageWidth = document.pages.firstOrNull()?.let { PageCropTransform.visibleWidth(it).roundToInt() } ?: WebtoonSlices.WIDTH_RANGE.last
    var width by remember(document.id) { mutableStateOf(pageWidth.coerceIn(WebtoonSlices.WIDTH_RANGE).toString()) }
    var height by remember(document.id) { mutableStateOf(WebtoonSlices.DEFAULT_SLICE_HEIGHT.toString()) }
    val widthValue = width.toIntOrNull()?.takeIf { it in WebtoonSlices.WIDTH_RANGE }
    val heightValue = height.toIntOrNull()?.takeIf { it in WebtoonSlices.SLICE_RANGE }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export webtoon", "导出条漫")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelField(tr("Width (px)", "宽度（px）"), width, widthValue == null) { width = it }
            PixelField(tr("Height (px)", "高度（px）"), height, heightValue == null) { height = it }
        }
    }, confirmButton = {
        TextButton({ if (widthValue != null && heightValue != null) onExport(widthValue, heightValue) },
            enabled = widthValue != null && heightValue != null) { Text(tr("Export", "导出")) }
    }, dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun PixelField(label: String, value: String, error: Boolean, onValue: (String) -> Unit) {
    StudioOutlinedTextField(value, { typed -> onValue(typed.filter(Char::isDigit).take(5)) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, isError = error, inlineLabelWidth = 96.dp,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
