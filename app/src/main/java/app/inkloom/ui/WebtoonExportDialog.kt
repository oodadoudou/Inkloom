package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import app.inkloom.document.WebtoonExportOptions
import app.inkloom.document.WebtoonFormat
import app.inkloom.document.WebtoonLayout
import app.inkloom.document.WebtoonSlices
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/**
 * CSP's File > Export webtoon: JPEG or PNG; output size as a scale of the page or a width; all pages
 * or a range; and each page separately, all as one continuous page, or divided vertically.
 */
@Composable
internal fun WebtoonExportDialog(document: InkDocument, language: UiLanguage, onDismiss: () -> Unit, onExport: (WebtoonExportOptions) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val pageWidth = document.pages.firstOrNull()?.let { PageCropTransform.visibleWidth(it).roundToInt() } ?: WebtoonSlices.WIDTH_RANGE.last
    var format by remember(document.id) { mutableStateOf(WebtoonFormat.PNG) }
    var byScale by remember(document.id) { mutableStateOf(false) }
    var scale by remember(document.id) { mutableStateOf("100") }
    var width by remember(document.id) { mutableStateOf(pageWidth.coerceIn(WebtoonSlices.WIDTH_RANGE).toString()) }
    var allPages by remember(document.id) { mutableStateOf(true) }
    var first by remember(document.id) { mutableStateOf("1") }
    var last by remember(document.id) { mutableStateOf(document.pages.size.toString()) }
    var layout by remember(document.id) { mutableStateOf(WebtoonLayout.DIVIDE) }
    var height by remember(document.id) { mutableStateOf(WebtoonSlices.DEFAULT_SLICE_HEIGHT.toString()) }
    val widthValue = (if (byScale) scale.toIntOrNull()?.takeIf { it in 1..1000 }?.let { (pageWidth * it / 100f).roundToInt() } else width.toIntOrNull())
        ?.takeIf { it in WebtoonSlices.WIDTH_RANGE }
    val heightValue = height.toIntOrNull()?.takeIf { it in WebtoonSlices.SLICE_RANGE }
    val firstValue = first.toIntOrNull()?.takeIf { it in 1..document.pages.size }
    val lastValue = last.toIntOrNull()?.takeIf { firstValue != null && it in firstValue..document.pages.size }
    val ready = widthValue != null && (layout != WebtoonLayout.DIVIDE || heightValue != null) && (allPages || lastValue != null)
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Export webtoon", "导出条漫")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PropertyChoice(tr("Format", "格式"), listOf("JPEG", "PNG"), format.ordinal, { format = WebtoonFormat.entries[it] })
            PropertyChoice(tr("Output size", "输出尺寸"), listOf(tr("Scale ratio", "缩放率"), tr("Specify width", "指定宽度")),
                if (byScale) 0 else 1, { byScale = it == 0 })
            if (byScale) PixelField(tr("Scale (%)", "缩放率（%）"), scale, widthValue == null) { scale = it }
            else PixelField(tr("Width (px)", "宽度（px）"), width, widthValue == null) { width = it }
            PropertyChoice(tr("Pages", "页面"), listOf(tr("All pages", "全部页面"), tr("Specify pages", "指定页面")), if (allPages) 0 else 1, { allPages = it == 0 })
            if (!allPages) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelField(tr("Start page", "起始页"), first, firstValue == null, Modifier.weight(1f)) { first = it }
                PixelField(tr("End page", "结束页"), last, lastValue == null, Modifier.weight(1f)) { last = it }
            }
            PropertyChoice(tr("Export", "导出方式"), listOf(tr("Pages separately", "按页分别导出"), tr("One continuous page", "作为一张连续页面"),
                tr("Divide vertically", "纵向分割")), layout.ordinal, { layout = WebtoonLayout.entries[it] })
            if (layout == WebtoonLayout.DIVIDE) PixelField(tr("Height (px)", "高度（px）"), height, heightValue == null) { height = it }
        }
    }, confirmButton = {
        TextButton({
            val w = widthValue ?: return@TextButton
            onExport(WebtoonExportOptions(w, format, layout, heightValue ?: WebtoonSlices.DEFAULT_SLICE_HEIGHT,
                firstPage = if (allPages) 0 else (firstValue ?: 1) - 1, lastPage = if (allPages) Int.MAX_VALUE else (lastValue ?: 1) - 1))
        }, enabled = ready) { Text(tr("Export", "导出")) }
    }, dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun PixelField(label: String, value: String, error: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), onValue: (String) -> Unit) {
    StudioOutlinedTextField(value, { typed -> onValue(typed.filter(Char::isDigit).take(5)) }, modifier,
        label = { Text(label) }, singleLine = true, isError = error, inlineLabelWidth = 96.dp,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
