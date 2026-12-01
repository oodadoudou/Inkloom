package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkPage
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerStyle
import app.inkloom.document.RasterCenterlineTrace
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** The layers CSP's New layer dialog makes. */
internal enum class NewLayerKind { RASTER, VECTOR, FOLDER }

/** The open New layer and Convert layer dialogs; the layer palette and menus open them. */
internal object LayerDialogState {
    /** The New layer dialog: what it makes, and how (the palette's own creation command). */
    var newLayer by mutableStateOf<Pair<NewLayerKind, () -> Unit>?>(null)
    /** The Convert layer dialog: the layer, and whether it starts on Vector. */
    var convert by mutableStateOf<Pair<String, Boolean>?>(null)

    fun openNewLayer(kind: NewLayerKind, create: () -> Unit) { newLayer = kind to create }
}

/** CSP's vector settings when converting to a vector layer. */
internal data class VectorConversionSettings(val maximumLineWidth: Float = 20f, val correction: Float = 50f, val densityThreshold: Float = 50f) {
    /** The tracer's settings: density threshold as the opacity (or darkness) counted as ink, correction as smoothing. */
    fun trace(): RasterCenterlineTrace.Settings = RasterCenterlineTrace.Settings(
        alphaThreshold = (densityThreshold / 100f * 255f).roundToInt().coerceIn(1, 255),
        maximumLuminance = (1f - densityThreshold / 100f).coerceIn(.01f, .99f),
        simplifyTolerance = (.1f + correction / 100f * 3f),
    )
}

/** What the Convert layer dialog asks for. */
internal data class LayerConversionRequest(val layerId: String, val vector: Boolean, val style: LayerStyle, val keepOriginal: Boolean,
    val vectorSettings: VectorConversionSettings)

/** The New layer and Convert layer dialogs while open: [onConvert] runs a conversion. */
@Composable
internal fun LayerDialogsHost(page: InkPage, canvas: InkCanvasView?, language: UiLanguage, onConvert: (LayerConversionRequest) -> Unit) {
    LayerDialogState.newLayer?.let { (kind, create) ->
        val prefix = when (kind) { NewLayerKind.RASTER -> "Layer"; NewLayerKind.VECTOR -> "Vector"; NewLayerKind.FOLDER -> "Folder" }
        val names = page.layers.mapTo(hashSetOf()) { it.name }
        val suggested = generateSequence(1) { it + 1 }.map { "$prefix $it" }.first { it !in names }
        NewLayerDialog(kind, suggested, canvas?.basicExpression, language, onDismiss = { LayerDialogState.newLayer = null }) { style ->
            LayerDialogState.newLayer = null
            canvas?.pendingLayerStyle = style::applied
            create()
        }
    }
    LayerDialogState.convert?.let { (layerId, vector) ->
        val layer = page.layers.firstOrNull { it.id == layerId }
        if (layer == null) LayerDialogState.convert = null
        else ConvertLayerDialog(layer.name, layer.expressionColor?.mode, layer.blendMode, vector, language,
            onDismiss = { LayerDialogState.convert = null }) { toVector, style, keep, settings ->
            LayerDialogState.convert = null
            onConvert(LayerConversionRequest(layerId, toVector, style, keep, settings))
        }
    }
}

@Composable
private fun StyleFields(name: String, onName: (String) -> Unit, expression: LayerExpressionMode?, onExpression: ((LayerExpressionMode?) -> Unit)?,
    blend: LayerBlendMode, onBlend: (LayerBlendMode) -> Unit, language: UiLanguage) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioOutlinedTextField(name, { onName(it.take(LayerStyle.MAX_NAME)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Name", "名称")) })
    if (onExpression != null) {
        val expressions = listOf(null, LayerExpressionMode.GRAY, LayerExpressionMode.MONOCHROME)
        PropertyChoice(tr("Expression color", "表现色"), listOf(tr("Color", "彩色"), tr("Gray", "灰色"), tr("Monochrome", "黑白")),
            expressions.indexOf(expression), { onExpression(expressions[it]) })
    }
    val modes = LayerBlendMode.entries
    PropertyChoice(tr("Blending mode", "混合模式"), modes.map { LayerBlendModeDisplayName.of(it, language) }, modes.indexOf(blend), { onBlend(modes[it]) })
}

/** CSP's New layer dialog: name, expression colour (not for folders) and blending mode. */
@Composable
private fun NewLayerDialog(kind: NewLayerKind, suggested: String, basic: LayerExpressionMode?, language: UiLanguage, onDismiss: () -> Unit, onCreate: (LayerStyle) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var name by remember { mutableStateOf(suggested) }
    // CSP: a new layer starts in the work's basic expression colour.
    var expression by remember { mutableStateOf(basic) }
    var blend by remember { mutableStateOf(LayerBlendMode.NORMAL) }
    val title = when (kind) {
        NewLayerKind.RASTER -> tr("New raster layer", "新建栅格图层")
        NewLayerKind.VECTOR -> tr("New vector layer", "新建矢量图层")
        NewLayerKind.FOLDER -> tr("New layer folder", "新建图层文件夹")
    }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.dialogContentWidth(320.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            StyleFields(name, { name = it }, expression, if (kind == NewLayerKind.FOLDER) null else ({ expression = it }), blend, { blend = it }, language)
        }
    }, confirmButton = { TextButton(onClick = { onCreate(LayerStyle(name, expression, blend)) }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}

/**
 * CSP's Convert layer: the new type (raster or vector), name, expression colour, blending mode,
 * Keep original layer, and for a vector layer its settings.
 */
@Composable
private fun ConvertLayerDialog(currentName: String, currentExpression: LayerExpressionMode?, currentBlend: LayerBlendMode, startVector: Boolean,
    language: UiLanguage, onDismiss: () -> Unit, onConvert: (Boolean, LayerStyle, Boolean, VectorConversionSettings) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var vector by remember { mutableStateOf(startVector) }
    var name by remember { mutableStateOf(currentName) }
    var expression by remember { mutableStateOf(currentExpression) }
    var blend by remember { mutableStateOf(currentBlend) }
    var keep by remember { mutableStateOf(false) }
    var maximum by remember { mutableFloatStateOf(VectorConversionSettings().maximumLineWidth) }
    var correction by remember { mutableFloatStateOf(VectorConversionSettings().correction) }
    var density by remember { mutableFloatStateOf(VectorConversionSettings().densityThreshold) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Convert layer", "转换图层")) }, text = {
        Column(Modifier.dialogContentWidth(340.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            PropertyChoice(tr("Type", "类型"), listOf(tr("Raster layer", "栅格图层"), tr("Vector layer", "矢量图层")), if (vector) 1 else 0, { vector = it == 1 })
            StyleFields(name, { name = it }, expression, { expression = it }, blend, { blend = it }, language)
            PropertySwitch(tr("Keep original layer", "保留原图层"), keep, { keep = it })
            if (vector) {
                PropertyBar(tr("Maximum line width", "最大线宽"), maximum, 1f..200f, { maximum = it.roundToInt().toFloat() }, {}, { "${it.roundToInt()} px" })
                PropertyBar(tr("Correction", "修正"), correction, 0f..100f, { correction = it.roundToInt().toFloat() }, {}, { "${it.roundToInt()}" })
                PropertyBar(tr("Density threshold", "浓度阈值"), density, 1f..100f, { density = it.roundToInt().toFloat() }, {}, { "${it.roundToInt()}%" })
            }
        }
    }, confirmButton = { TextButton(onClick = { onConvert(vector, LayerStyle(name, expression, blend), keep, VectorConversionSettings(maximum, correction, density)) }) {
        Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } })
}
