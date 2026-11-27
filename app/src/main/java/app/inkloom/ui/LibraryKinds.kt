package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.DocumentKind
import app.inkloom.document.DocumentKinds
import app.inkloom.document.InkDocument
import app.inkloom.document.PaperColorCatalog
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/** The kinds as the library names them. */
@Composable
internal fun documentKindLabel(kind: DocumentKind): String = when (kind) {
    DocumentKind.NOTEBOOK -> tr("Notebook", "笔记")
    DocumentKind.CANVAS -> tr("Canvas", "画布")
    DocumentKind.PIXEL -> tr("Pixel", "像素")
}

/** The second line of a library card: a notebook's page count, a picture's size. */
@Composable
internal fun documentSizeLabel(document: InkDocument): String =
    if (document.kind.isPicture) document.pages.first().let { "${it.width.toInt()} × ${it.height.toInt()}" } else pageCount(document.pages.size)

/** The size chosen for a new picture, or null when the custom size is out of range. */
internal fun pictureSize(kind: DocumentKind, key: String, width: String, height: String): Pair<Int, Int>? {
    val preset = (if (kind == DocumentKind.PIXEL) DocumentKinds.pixelPresets else DocumentKinds.canvasPresets).firstOrNull { it.key == key }
    if (preset != null) return preset.width to preset.height
    val w = width.trim().toIntOrNull() ?: return null
    val h = height.trim().toIntOrNull() ?: return null
    val range = DocumentKinds.sides(kind)
    return (w to h).takeIf { w in range && h in range }
}

internal const val CUSTOM_SIZE_KEY = "custom"

/** The resolution typed for a new picture, or null for the kind's default (an empty field). */
internal fun pictureDpi(kind: DocumentKind, text: String): Int? =
    text.trim().takeIf { it.isNotEmpty() && kind != DocumentKind.PIXEL }?.toIntOrNull()

/** Whether the typed resolution can be used: empty (the default) or within [DocumentKinds.dpiRange]. */
internal fun validPictureDpi(kind: DocumentKind, text: String): Boolean =
    kind == DocumentKind.PIXEL || text.isBlank() || pictureDpi(kind, text)?.let { it in DocumentKinds.dpiRange } == true

/** A preset as the size list names it: "A4 · 2480 × 3508 px". */
@Composable
private fun sizePresetName(preset: DocumentKinds.SizePreset): String {
    val size = "${preset.width} × ${preset.height} px"
    return when (preset.key) {
        "a4" -> "A4 · $size"
        "square" -> "${tr("Square", "方形")} · $size"
        "screen" -> "${tr("Screen", "屏幕")} · $size"
        else -> size
    }
}

/**
 * Size, resolution and paper for a new canvas or pixel file, as CSP's New dialog: a preset list that
 * names each size, width and height in px always in view (typing makes it custom), and the dpi.
 */
@Composable
internal fun PictureCreateFields(
    kind: DocumentKind,
    sizeKey: String, onSizeKey: (String) -> Unit,
    width: String, onWidth: (String) -> Unit,
    height: String, onHeight: (String) -> Unit,
    paperColor: Long, onPaperColor: (Long) -> Unit,
    dpi: String = "", onDpi: (String) -> Unit = {},
    /** False when the size comes from elsewhere (a comic page setup). */
    showSize: Boolean = true,
) {
    val presets = if (kind == DocumentKind.PIXEL) DocumentKinds.pixelPresets else DocumentKinds.canvasPresets
    val preset = presets.firstOrNull { it.key == sizeKey }
    if (showSize) {
        val names = presets.map { sizePresetName(it) } + tr("Custom", "自定义")
        PropertyChoice(tr("Size", "尺寸"), names, preset?.let(presets::indexOf) ?: presets.size, { index ->
            if (index == presets.size) preset?.let { onWidth(it.width.toString()); onHeight(it.height.toString()) }
            onSizeKey(presets.getOrNull(index)?.key ?: CUSTOM_SIZE_KEY)
        })
        // Typing a side makes the size custom, starting from the preset's other side.
        fun custom(change: () -> Unit) {
            if (preset != null) { onWidth(preset.width.toString()); onHeight(preset.height.toString()); onSizeKey(CUSTOM_SIZE_KEY) }
            change()
        }
        val shownWidth = preset?.width?.toString() ?: width
        val shownHeight = preset?.height?.toString() ?: height
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioOutlinedTextField(shownWidth, { value -> custom { onWidth(value.filter(Char::isDigit).take(5)) } }, label = { Text(tr("Width (px)", "宽 (px)")) },
                singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Text("×", color = MutedInk)
            StudioOutlinedTextField(shownHeight, { value -> custom { onHeight(value.filter(Char::isDigit).take(5)) } }, label = { Text(tr("Height (px)", "高 (px)")) },
                singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        val range = DocumentKinds.sides(kind)
        if (pictureSize(kind, sizeKey, width, height) == null) Text(tr("${range.first}–${range.last} px a side", "每边 ${range.first}–${range.last} px"), color = Ink, fontSize = 12.sp)
    }
    if (kind != DocumentKind.PIXEL) {
        StudioOutlinedTextField(dpi.ifEmpty { DocumentKinds.defaultDpi(kind).toString() }, { onDpi(it.filter(Char::isDigit).take(4)) },
            label = { Text(tr("Resolution (dpi)", "分辨率 (dpi)")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (!validPictureDpi(kind, dpi)) Text("${DocumentKinds.dpiRange.first}–${DocumentKinds.dpiRange.last} dpi", color = Ink, fontSize = 12.sp)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Paper color", "纸张颜色"), Modifier.weight(1f), color = Ink, fontSize = 12.sp)
        PaperColorCatalog.options.forEach { option ->
            val label = paperColorName(option)
            val description = tr("Paper color $label", "纸张颜色 $label")
            Box(
                Modifier.size(34.dp).background(Color(option.colorArgb), CircleShape)
                    .border(if (paperColor == option.colorArgb) 2.dp else 1.dp, if (paperColor == option.colorArgb) Ink else OutlineSoft, CircleShape)
                    .clickable { onPaperColor(option.colorArgb) }
                    .semantics { contentDescription = description },
            )
        }
    }
}

/**
 * Switches a file's type. A multi-page notebook becoming a picture asks first whether each page
 * should become its own file; keeping them together keeps every page, shown again as a notebook.
 */
@Composable
internal fun DocumentKindDialog(document: InkDocument, onDismiss: () -> Unit, onChange: (DocumentKind, Boolean) -> Unit) {
    var chosen by remember { mutableStateOf<DocumentKind?>(null) }
    val pending = chosen
    if (pending == null) StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Type", "类型")) }, text = {
        Column {
            DocumentKind.entries.forEach { kind ->
                Row(Modifier.fillMaxWidth().height(44.dp).clickable {
                    if (kind == document.kind) onDismiss()
                    else if (DocumentKinds.asksToSplit(document, kind)) chosen = kind
                    else { onChange(kind, false); onDismiss() }
                }, verticalAlignment = Alignment.CenterVertically) {
                    StudioRadioButton(kind == document.kind, null)
                    Text(documentKindLabel(kind), Modifier.width(200.dp))
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
    else StudioDialog(onDismissRequest = onDismiss,
        title = { Text(tr("Split ${document.pages.size} pages into separate pictures?", "把 ${document.pages.size} 页拆成单独的图片？")) },
        confirmButton = { TextButton({ onChange(pending, true); onDismiss() }) { Text(tr("Split", "拆分")) } },
        dismissButton = { TextButton({ onChange(pending, false); onDismiss() }) { Text(tr("Keep together", "保持一个文件")) } })
}
