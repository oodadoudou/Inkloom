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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import app.inkloom.document.CanvasSizing
import app.inkloom.document.CanvasUnit
import app.inkloom.document.DocumentKind
import app.inkloom.settings.CanvasPreset
import kotlin.math.roundToInt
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

/**
 * The size chosen for a new picture in pixels, or null when the custom size is out of range. A
 * custom size is typed in [unit], converted at [dpi].
 */
internal fun pictureSize(kind: DocumentKind, key: String, width: String, height: String,
    unit: CanvasUnit = CanvasUnit.PIXELS, dpi: Int = DocumentKinds.defaultDpi(kind)): Pair<Int, Int>? {
    val preset = (if (kind == DocumentKind.PIXEL) DocumentKinds.pixelPresets else DocumentKinds.canvasPresets).firstOrNull { it.key == key }
    if (preset != null) return preset.width to preset.height
    val typed = if (kind == DocumentKind.PIXEL) CanvasUnit.PIXELS else unit
    fun side(text: String) = text.trim().toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
        ?.let { CanvasSizing.toPixels(it, typed, dpi.toFloat()).roundToInt() }
    val w = side(width) ?: return null
    val h = side(height) ?: return null
    val range = DocumentKinds.sides(kind)
    return (w to h).takeIf { w in range && h in range }
}

/** The size key of a saved preset. */
internal fun savedSizeKey(name: String) = "saved:$name"

/** A side as the size fields show it: whole numbers plain, others to two places. */
internal fun sideText(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else String.format(java.util.Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')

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
    val size = "${preset.width} × ${preset.height} px" + preset.dpi?.let { " · $it dpi" }.orEmpty()
    return when (preset.key) {
        "a4" -> "A4 · $size"
        "large" -> "${tr("Large", "大图")} · $size"
        "square", "square1000", "square1500" -> "${tr("Square", "方形")} · $size"
        "screen" -> "${tr("Screen", "屏幕")} · $size"
        else -> size
    }
}

/**
 * Size, resolution and paper for a new canvas or pixel file, as the New dialog: a preset list that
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
    unit: CanvasUnit = CanvasUnit.PIXELS, onUnit: (CanvasUnit) -> Unit = {},
    saved: List<CanvasPreset> = emptyList(), onRegister: ((String) -> Unit)? = null, onDeleteSaved: (String) -> Unit = {},
) {
    val presets = if (kind == DocumentKind.PIXEL) DocumentKinds.pixelPresets else DocumentKinds.canvasPresets
    val preset = presets.firstOrNull { it.key == sizeKey }
    val savedPreset = saved.firstOrNull { savedSizeKey(it.name) == sizeKey }
    val shownUnit = if (kind == DocumentKind.PIXEL) CanvasUnit.PIXELS else unit
    val density = (pictureDpi(kind, dpi) ?: DocumentKinds.defaultDpi(kind)).toFloat()
    var registering by remember { mutableStateOf(false) }
    if (registering && onRegister != null) RegisterPresetDialog({ registering = false }) { onRegister(it); registering = false }
    if (showSize) {
        val shownSaved = if (kind == DocumentKind.PIXEL) emptyList() else saved
        val names = presets.map { sizePresetName(it) } + shownSaved.map { it.name } + tr("Custom", "自定义")
        val selected = preset?.let(presets::indexOf) ?: savedPreset?.let { presets.size + shownSaved.indexOf(it) } ?: names.lastIndex
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            PropertyChoice(tr("Size", "尺寸"), names, selected, { index ->
                val chosenSaved = shownSaved.getOrNull(index - presets.size)
                when {
                    index < presets.size -> { presets[index].dpi?.let { onDpi(it.toString()) }; onSizeKey(presets[index].key) }
                    chosenSaved != null -> {
                        onUnit(chosenSaved.unit); onWidth(sideText(chosenSaved.width)); onHeight(sideText(chosenSaved.height))
                        onDpi(chosenSaved.dpi.toString()); onSizeKey(savedSizeKey(chosenSaved.name))
                    }
                    else -> {
                        preset?.let { onWidth(sideText(CanvasSizing.fromPixels(it.width.toFloat(), shownUnit, density)))
                            onHeight(sideText(CanvasSizing.fromPixels(it.height.toFloat(), shownUnit, density))) }
                        onSizeKey(CUSTOM_SIZE_KEY)
                    }
                }
            }, Modifier.weight(1f))
            if (savedPreset != null) IconButton({ onDeleteSaved(savedPreset.name); onSizeKey(CUSTOM_SIZE_KEY) }) {
                Icon(InkloomIcons.Trash, tr("Delete preset", "删除预设"))
            } else if (onRegister != null && kind != DocumentKind.PIXEL) IconButton({ registering = true },
                enabled = pictureSize(kind, sizeKey, width, height, shownUnit, density.toInt()) != null) {
                Icon(InkloomIcons.Plus, tr("Register to preset", "登录到预设"))
            }
        }
        // Typing a side makes the size custom, starting from the preset's other side.
        fun custom(change: () -> Unit) {
            if (preset != null) {
                onWidth(sideText(CanvasSizing.fromPixels(preset.width.toFloat(), shownUnit, density)))
                onHeight(sideText(CanvasSizing.fromPixels(preset.height.toFloat(), shownUnit, density)))
            }
            onSizeKey(CUSTOM_SIZE_KEY)
            change()
        }
        val shownWidth = preset?.let { sideText(CanvasSizing.fromPixels(it.width.toFloat(), shownUnit, density)) } ?: width
        val shownHeight = preset?.let { sideText(CanvasSizing.fromPixels(it.height.toFloat(), shownUnit, density)) } ?: height
        val whole = shownUnit == CanvasUnit.PIXELS
        fun typed(value: String) = value.filter { it.isDigit() || (!whole && it == '.') }.take(8)
        val suffix = canvasUnitName(shownUnit)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioOutlinedTextField(shownWidth, { value -> custom { onWidth(typed(value)) } }, label = { Text(tr("Width ($suffix)", "宽 ($suffix)")) },
                singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            Text("×", color = MutedInk)
            StudioOutlinedTextField(shownHeight, { value -> custom { onHeight(typed(value)) } }, label = { Text(tr("Height ($suffix)", "高 ($suffix)")) },
                singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
        if (kind != DocumentKind.PIXEL) PropertyChoice(tr("Unit", "单位"), CanvasUnit.entries.map { canvasUnitName(it) }, shownUnit.ordinal, { index ->
            val next = CanvasUnit.entries[index]
            if (preset == null) {
                fun converted(text: String) = text.toFloatOrNull()?.let { sideText(CanvasSizing.fromPixels(CanvasSizing.toPixels(it, shownUnit, density), next, density)) } ?: text
                onWidth(converted(width)); onHeight(converted(height))
                if (savedPreset != null) onSizeKey(CUSTOM_SIZE_KEY)
            }
            onUnit(next)
        })
        val range = DocumentKinds.sides(kind)
        if (pictureSize(kind, sizeKey, width, height, shownUnit, density.toInt()) == null) Text(tr("${range.first}–${range.last} px a side", "每边 ${range.first}–${range.last} px"), color = Ink, fontSize = 12.sp)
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
    // A pixel file's pages are whole sizes up to 1024 px: say what they become before switching.
    var resizing by remember { mutableStateOf<Pair<DocumentKind, Boolean>?>(null) }
    fun proceed(kind: DocumentKind, split: Boolean) {
        if (kind == DocumentKind.PIXEL && DocumentKinds.pixelResizes(document).isNotEmpty()) resizing = kind to split
        else { onChange(kind, split); onDismiss() }
    }
    val pending = chosen
    resizing?.let { (kind, split) ->
        val sizes = DocumentKinds.pixelResizes(document).values.distinct()
        StudioDialog(onDismissRequest = onDismiss,
            title = { Text(sizes.singleOrNull()?.let { (w, h) -> tr("Resize to $w × $h px?", "调整为 $w × $h 像素？") }
                ?: tr("Resize pages to at most 1024 px a side?", "把页面调整为每边最多 1024 像素？")) },
            confirmButton = { TextButton({ onChange(kind, split); onDismiss() }) { Text(tr("Resize", "调整")) } },
            dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
        return
    }
    if (pending == null) StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Type", "类型")) }, text = {
        Column {
            DocumentKind.entries.forEach { kind ->
                Row(Modifier.fillMaxWidth().height(44.dp).clickable {
                    if (kind == document.kind) onDismiss()
                    else if (DocumentKinds.asksToSplit(document, kind)) chosen = kind
                    else proceed(kind, false)
                }, verticalAlignment = Alignment.CenterVertically) {
                    StudioRadioButton(kind == document.kind, null)
                    Text(documentKindLabel(kind), Modifier.width(200.dp))
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
    else StudioDialog(onDismissRequest = onDismiss,
        title = { Text(tr("Split ${document.pages.size} pages into separate pictures?", "把 ${document.pages.size} 页拆成单独的图片？")) },
        confirmButton = { TextButton({ proceed(pending, true) }) { Text(tr("Split", "拆分")) } },
        dismissButton = { TextButton({ proceed(pending, false) }) { Text(tr("Keep together", "保持一个文件")) } })
}
