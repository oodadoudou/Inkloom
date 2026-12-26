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
import app.inkloom.engine.v5.tools.PixelInterpolation
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** Canvas properties' work settings: basic expression colour, default frequency, timelapse and a template to add. */
internal data class CanvasWork(val expression: LayerExpressionMode?, val frequency: Float, val timelapse: Boolean, val templateId: String? = null)

/** Canvas properties' Marks: comic print marks added through Page setup, or deleted. */
internal class CanvasMarks(val present: Boolean, val onPageSetup: () -> Unit, val onDelete: () -> Unit)

/**
 * Canvas properties: size and resolution (cropped, extended or resampled), paper, basic
 * expression colour and default frequency, print marks, template and timelapse. [onApply] gets the
 * size change, null when the size, resolution and paper stay. [onDrag] closes it to drag the size on the canvas.
 */
@Composable
internal fun CanvasSizeDialog(page: InkPage, language: UiLanguage, busy: Boolean,
    onDismiss: () -> Unit, onDrag: () -> Unit, work: CanvasWork, templates: List<Material>, marks: CanvasMarks?,
    onApply: (CanvasSizeRequest?, CanvasWork) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var workState by remember { mutableStateOf(work) }
    var templateMenu by remember { mutableStateOf(false) }
    var width by remember { mutableStateOf(PageCropTransform.visibleWidth(page).toInt().toString()) }
    var height by remember { mutableStateOf(PageCropTransform.visibleHeight(page).toInt().toString()) }
    var dpi by remember { mutableStateOf(page.dpi.toInt().toString()) }
    var unit by remember { mutableStateOf(CanvasUnit.PIXELS) }
    var unitMenu by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(CanvasResizeMode.CANVAS) }
    var anchor by remember { mutableStateOf(CanvasAnchor.CENTER) }
    // A pixel page resizes with hard edges, so its pixels stay square.
    var interpolation by remember { mutableStateOf(if (page.pixelArt) PixelInterpolation.HARD else PixelInterpolation.SMOOTH) }
    var interpolationMenu by remember { mutableStateOf(false) }
    val paperBackground = page.background as? PageBackground.Paper
    var paper by remember { mutableStateOf(paperBackground?.colorArgb) }
    var paperPicker by remember { mutableStateOf(false) }
    if (paperPicker) StandardColorPickerDialog((paper ?: PaperColorCatalog.WHITE).toInt(), language,
        onConfirm = { paper = (it.toLong() and 0xFFFFFFFFL) or 0xFF000000L; paperPicker = false }, onDismiss = { paperPicker = false })
    val request = runCatching { CanvasSizeRequest(width.toFloat(), height.toFloat(), dpi.toFloat(), unit, mode, anchor,
        paperColorArgb = paper?.takeIf { it != paperBackground?.colorArgb }, interpolation = interpolation).also { it.pixels() } }.getOrNull()
    val currentWidth = PageCropTransform.visibleWidth(page).toInt()
    val currentHeight = PageCropTransform.visibleHeight(page).toInt()
    val sizeChanged = request?.let { it.pixels() != (currentWidth to currentHeight) || it.dpi != page.dpi || it.paperColorArgb != null } ?: true
    StudioDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(tr("Canvas properties", "画布属性")) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            val unitLabel = canvasUnitName(unit)
            fun unitName(value: CanvasUnit) = when (value) { CanvasUnit.PIXELS -> tr("Pixels", "像素"); CanvasUnit.MILLIMETERS -> tr("Millimeters", "毫米")
                CanvasUnit.CENTIMETERS -> tr("Centimeters", "厘米"); CanvasUnit.INCHES -> tr("Inches", "英寸"); CanvasUnit.POINTS -> tr("Points", "点") }
            StudioOutlinedTextField(width, { width = it.take(12) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Width", "宽度")) },
                suffix = { Text(unitLabel) }, inlineLabelWidth = 96.dp)
            StudioOutlinedTextField(height, { height = it.take(12) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Height", "高度")) },
                suffix = { Text(unitLabel) }, inlineLabelWidth = 96.dp)
            StudioDropdownField(unitName(unit), unitMenu, { unitMenu = it }, label = tr("Unit", "单位")) {
                CanvasUnit.entries.forEach { next ->
                    StudioMenuItem(text = { Text(unitName(next)) }, onClick = {
                        val density = dpi.toFloatOrNull() ?: page.dpi
                        width = width.toFloatOrNull()?.let { CanvasSizing.fromPixels(CanvasSizing.toPixels(it, unit, density), next, density).toString() } ?: width
                        height = height.toFloatOrNull()?.let { CanvasSizing.fromPixels(CanvasSizing.toPixels(it, unit, density), next, density).toString() } ?: height
                        unit = next; unitMenu = false
                    })
                }
            }
            StudioButton(tr("Drag on the canvas…", "在画布上拖动…"), onDrag, Modifier.padding(vertical = 4.dp))
            StudioOutlinedTextField(dpi, { dpi = it.take(8) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("DPI") },
                suffix = { Text("dpi") }, inlineLabelWidth = 96.dp)
            StudioSegmented(listOf(tr("Crop / extend canvas", "裁剪／扩展画布"), tr("Resample image", "重采样图像")),
                if (mode == CanvasResizeMode.CANVAS) 0 else 1, { mode = if (it == 0) CanvasResizeMode.CANVAS else CanvasResizeMode.RESAMPLE },
                label = tr("Change", "方式"))
            if (mode == CanvasResizeMode.RESAMPLE) {
                fun name(kind: PixelInterpolation) = when (kind) {
                    PixelInterpolation.SMOOTH -> tr("Smooth edges", "边缘平滑")
                    PixelInterpolation.HARD -> tr("Hard edges", "边缘硬")
                    PixelInterpolation.CLEAR -> tr("Clear edges", "边缘清晰")
                    PixelInterpolation.HIGH_ACCURACY -> tr("High accuracy", "高精度")
                    PixelInterpolation.SUPER_RESOLUTION -> tr("Super resolution", "超分辨率")
                }
                StudioDropdownField(name(interpolation), interpolationMenu, { interpolationMenu = it }, label = tr("Interpolation", "插值方法")) {
                    PixelInterpolation.entries.forEach { kind ->
                        StudioMenuItem(text = { Text(name(kind)) }, onClick = { interpolation = kind; interpolationMenu = false })
                    }
                }
            }
            if (mode == CanvasResizeMode.CANVAS) Row(Modifier.padding(vertical = 4.dp)) {
                Text(tr("Anchor", "锚点"), Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val labels = listOf("↖", "↑", "↗", "←", "•", "→", "↙", "↓", "↘")
                    repeat(3) { row -> Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { repeat(3) { col ->
                        val next = CanvasAnchor.entries[row * 3 + col]
                        Box(Modifier.size(30.dp)
                            .background(if (anchor == next) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLowest)
                            .border(1.dp, MaterialTheme.colorScheme.outline)
                            .selectable(anchor == next, role = Role.RadioButton) { anchor = next }, contentAlignment = Alignment.Center) {
                            Text(labels[row * 3 + col], style = MaterialTheme.typography.labelMedium)
                        }
                    } } }
                }
            }
            if (paperBackground != null) Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                // The basic canvas settings include the paper colour; it changes only the paper, never the layers.
                Text(tr("Paper color", "纸张颜色"), Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperColorCatalog.options.forEach { option ->
                        val chosen = paper == option.colorArgb
                        val swatchName = tr("Paper color ${paperColorName(option)}", "纸张颜色 ${paperColorName(option)}")
                        Box(Modifier.size(24.dp).background(androidx.compose.ui.graphics.Color(option.colorArgb))
                            .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                            .selectable(chosen, role = Role.RadioButton) { paper = option.colorArgb }
                            .semantics { contentDescription = swatchName })
                    }
                    StudioButton(tr("Custom…", "自定义…"), { paperPicker = true }) {
                        Box(Modifier.size(14.dp).background(androidx.compose.ui.graphics.Color(paper ?: PaperColorCatalog.WHITE)))
                    }
                }
            }
            CompositionLocalProvider(LocalUiLanguage provides language) {
                ExpressionFields(workState.expression, { workState = workState.copy(expression = it) }, workState.frequency, { workState = workState.copy(frequency = it) })
            }
            if (marks != null) Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr("Marks", "标记"), Modifier.width(96.dp), style = MaterialTheme.typography.bodySmall)
                if (marks.present) {
                    StudioButton(tr("Page setup…", "页面设置…"), marks.onPageSetup)
                    StudioButton(tr("Delete", "删除"), marks.onDelete)
                } else StudioButton(tr("Add…", "添加…"), marks.onPageSetup)
            }
            if (templates.isNotEmpty()) {
                val chosen = templates.firstOrNull { it.id == workState.templateId }
                StudioDropdownField(chosen?.name ?: tr("None", "无"), templateMenu, { templateMenu = it }, label = tr("Template", "模板")) {
                    StudioMenuItem(text = { Text(tr("None", "无")) }, onClick = { workState = workState.copy(templateId = null); templateMenu = false })
                    templates.forEach { material ->
                        StudioMenuItem(text = { Text(material.name) }, onClick = { workState = workState.copy(templateId = material.id); templateMenu = false })
                    }
                }
            }
            StudioCheckRow(tr("Record timelapse", "记录延时摄影"), workState.timelapse, { workState = workState.copy(timelapse = it) })
            request?.pixels()?.let { StudioNote(tr("Result: ${it.first} × ${it.second} px", "结果：${it.first} × ${it.second} px"), Modifier.padding(top = 4.dp)) }
                ?: StudioNote(tr("32–8192 px per side; DPI 1–2400", "每边 32–8192 px；DPI 1–2400"), Modifier.padding(top = 4.dp))
            if (busy && interpolation == PixelInterpolation.SUPER_RESOLUTION) {
                val progress by app.inkloom.ml.SuperResolution.progress.collectAsState()
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            } else if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { TextButton(enabled = request != null && !busy, onClick = { onApply(request?.takeIf { sizeChanged }, workState) }) { Text(tr("Apply", "应用")) } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}
