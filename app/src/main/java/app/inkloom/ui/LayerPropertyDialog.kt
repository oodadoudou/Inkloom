package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import app.inkloom.document.DEFAULT_LAYER_COLOR
import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerColorReplacement
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerTextureOverlay
import kotlin.math.roundToInt

/** Which colour of the layer property dialog is being picked. */
private enum class PickedColor { EDGE, LAYER_MAIN, LAYER_SUB }

/**
 * Layer property: border effect, tone, layer colour, expression colour and display decrease colour.
 * [layerColor] is null when the layer colour is off; [onApply] gets the effects and the layer colour.
 */
@Composable
internal fun LayerPropertyDialog(initial: LayerPropertyEffects, layerColor: LayerColorReplacement?, drawingColor: Int, subDrawingColor: Int,
    onDismiss: () -> Unit, allowTexture: Boolean = true, allowLayerColor: Boolean = true,
    onApply: (LayerPropertyEffects, LayerColorReplacement?) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    var color by remember { mutableStateOf(layerColor) }
    var picking by remember { mutableStateOf<PickedColor?>(null) }
    val language = LocalUiLanguage.current
    val edge = value.border as? LayerBorderEffect.Edge
    picking?.let { target ->
        val start = when (target) { PickedColor.EDGE -> edge?.colorArgb; PickedColor.LAYER_MAIN -> color?.darkArgb; PickedColor.LAYER_SUB -> color?.lightArgb }
        StandardColorPickerDialog((start ?: 0xFFFFFFFF).toInt(), language, onConfirm = { picked ->
            val argb = (picked.toLong() and 0xFFFFFFFFL) or 0xFF000000L
            when (target) {
                PickedColor.EDGE -> edge?.let { value = value.copy(border = it.copy(colorArgb = argb)) }
                PickedColor.LAYER_MAIN -> color = color?.copy(darkArgb = argb)
                PickedColor.LAYER_SUB -> color = color?.copy(lightArgb = argb)
            }
            picking = null
        }, onDismiss = { picking = null })
    }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Layer property", "图层属性")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BorderControls(value.border, { value = value.copy(border = it) }, onPickColor = { picking = PickedColor.EDGE })
            HorizontalDivider()
            ExtractLineControls(value.lines) { value = value.copy(lines = it) }
            HorizontalDivider()
            LayerToneControls(value.tone) { value = value.copy(tone = it) }
            if (allowLayerColor) {
                HorizontalDivider()
                LayerColorControls(color, drawingColor, subDrawingColor, { color = it }, { picking = it })
            }
            HorizontalDivider()
            ColorViewControls(tr("Expression color", "表现色"), value.expression, ActiveCanvasPreferences.value.layerPropertyDefaults.expression) { value = value.copy(expression = it) }
            HorizontalDivider()
            ColorViewControls(tr("Display decrease color", "减色显示"), value.decrease, ActiveCanvasPreferences.value.layerPropertyDefaults.decrease) { value = value.copy(decrease = it) }
            if (allowTexture) {
                HorizontalDivider()
                TextureOverlayControls(value.texture) { value = value.copy(texture = it) }
            }
        }
    }, confirmButton = { TextButton({ onApply(value, color) }) { Text(tr("Apply", "应用")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun BorderControls(border: LayerBorderEffect?, onChange: (LayerBorderEffect?) -> Unit, onPickColor: () -> Unit) {
    val max = LayerPropertyEffects.MAX_BORDER_PX
    val selected = when (border) { null -> 0; is LayerBorderEffect.Edge -> 1; is LayerBorderEffect.Watercolor -> 2 }
    StudioSegmented(listOf(tr("Off", "无"), tr("Edge", "边缘"), tr("Watercolor", "水彩边界")), selected, {
        val defaults = ActiveCanvasPreferences.value.layerPropertyDefaults
        onChange(when (it) { 1 -> border as? LayerBorderEffect.Edge ?: defaults.edge
            2 -> border as? LayerBorderEffect.Watercolor ?: defaults.watercolor; else -> null })
    }, label = tr("Border", "边界效果"))
    when (border) {
        is LayerBorderEffect.Edge -> {
            StudioSliderRow(tr("Thickness", "边缘粗细"), border.widthPx, .1f..max, { onChange(border.copy(widthPx = (it * 10f).roundToInt() / 10f)) }, unit = "px", decimals = 1)
            val placements = app.inkloom.engine.v5.selection.SelectionStrokePlacement.entries
            val language = LocalUiLanguage.current
            StudioSegmented(placements.map { strokePlacementLabel(it, language) }, placements.indexOf(border.placement),
                { onChange(border.copy(placement = placements[it])) }, label = tr("Position", "边缘位置"))
            StudioButton(tr("Color", "边缘颜色"), onPickColor) { Swatch(border.colorArgb) }
            PropertySwitch(tr("Anti-aliasing", "边缘抗锯齿"), border.antiAlias, { onChange(border.copy(antiAlias = it)) })
        }
        is LayerBorderEffect.Watercolor -> {
            StudioSliderRow(tr("Range", "范围"), border.rangePx, .1f..max, { onChange(border.copy(rangePx = (it * 10f).roundToInt() / 10f)) }, unit = "px", decimals = 1)
            StudioSliderRow(tr("Opacity", "透明度影响"), border.opacity * 100f, 0f..100f, { onChange(border.copy(opacity = it.roundToInt() / 100f)) }, unit = "%")
            StudioSliderRow(tr("Darkness", "明度影响"), border.darkness * 100f, 0f..100f, { onChange(border.copy(darkness = it.roundToInt() / 100f)) }, unit = "%")
            StudioSliderRow(tr("Blur width", "模糊宽度"), border.blurPx, 0f..max, { onChange(border.copy(blurPx = (it * 10f).roundToInt() / 10f)) }, unit = "px", decimals = 1)
            PropertySwitch(tr("Vivid edge", "边缘颜色鲜艳"), border.vivid, { onChange(border.copy(vivid = it)) })
        }
        null -> Unit
    }
}

/** Extract line as a layer property: on / off and the line settings of Convert to lines and tones. */
@Composable
private fun ExtractLineControls(lines: app.inkloom.document.LayerLineExtract?, onChange: (app.inkloom.document.LayerLineExtract?) -> Unit) {
    PropertySwitch(tr("Extract line", "提取线条"), lines != null, { onChange(if (it) lines ?: ActiveCanvasPreferences.value.layerPropertyDefaults.linesOrDefault else null) })
    if (lines == null) return
    LineExtractionRows(lines.parameters()) { onChange(app.inkloom.document.LayerLineExtract.of(it)) }
}

/** Layer color: the main colour replaces black, the sub colour white; the fill buttons take the drawing colours. */
@Composable
private fun LayerColorControls(color: LayerColorReplacement?, drawingColor: Int, subDrawingColor: Int,
    onChange: (LayerColorReplacement?) -> Unit, onPick: (PickedColor) -> Unit) {
    PropertySwitch(tr("Layer color", "图层颜色"), color != null, { onChange(if (it) color ?: DEFAULT_LAYER_COLOR else null) })
    if (color == null) return
    @Composable
    fun row(label: String, argb: Long, pick: PickedColor, drawing: Int, set: (Long) -> LayerColorReplacement) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudioButton(label, { onPick(pick) }) { Swatch(argb) }
            Spacer(Modifier.weight(1f))
            IconButton({ onChange(set((drawing.toLong() and 0xFFFFFFFFL) or 0xFF000000L)) }, Modifier.size(36.dp)) {
                Icon(InkloomIcons.Fill, "$label ${tr("Drawing color", "描绘色")}", Modifier.size(18.dp))
            }
        }
    }
    row(tr("Color", "颜色"), color.darkArgb, PickedColor.LAYER_MAIN, drawingColor) { color.copy(darkArgb = it) }
    row(tr("Sub color", "副色"), color.lightArgb, PickedColor.LAYER_SUB, subDrawingColor) { color.copy(lightArgb = it) }
}

/** Color / Gray / Monochrome with the colour and alpha thresholds; used by Expression color and Display decrease color. */
@Composable
private fun ColorViewControls(label: String, expression: LayerExpressionColor?, registered: LayerExpressionColor?, onChange: (LayerExpressionColor?) -> Unit) {
    val selected = when (expression?.mode) { null -> 0; LayerExpressionMode.GRAY -> 1; LayerExpressionMode.MONOCHROME -> 2 }
    StudioSegmented(listOf(tr("Color", "彩色"), tr("Gray", "灰色"), tr("Mono", "黑白")), selected, {
        onChange(when (it) { 1 -> (expression ?: registered ?: LayerExpressionColor()).copy(mode = LayerExpressionMode.GRAY)
            2 -> (expression ?: registered ?: LayerExpressionColor()).copy(mode = LayerExpressionMode.MONOCHROME); else -> null })
    }, label = label)
    if (expression?.mode != LayerExpressionMode.MONOCHROME) return
    StudioSliderRow(tr("Color threshold", "颜色阈值"), expression.threshold * 100f, 0f..100f, { onChange(expression.copy(threshold = it / 100f)) }, unit = "%")
    StudioSliderRow(tr("Alpha threshold", "透明度阈值"), expression.alphaThreshold * 100f, 0f..100f,
        { onChange(expression.copy(alphaThreshold = it / 100f)) }, unit = "%", enabled = expression.reflectOpacity)
    PropertySwitch(tr("Reflect layer opacity", "反映图层的不透明度"), expression.reflectOpacity, { onChange(expression.copy(reflectOpacity = it)) })
    PropertySwitch(tr("White", "白色"), expression.showWhite, { onChange(expression.copy(showWhite = it)) })
}

@Composable
private fun TextureOverlayControls(texture: LayerTextureOverlay?, onChange: (LayerTextureOverlay?) -> Unit) {
    PropertySwitch(tr("Texture overlay", "纹理合成"), texture != null, { onChange(if (it) texture ?: ActiveCanvasPreferences.value.layerPropertyDefaults.textureOrDefault else null) })
    if (texture == null) return
    PropertyBar(tr("Strength", "强度"), texture.strength * 100f, 0f..100f,
        { onChange(texture.copy(strength = it / 100f)) }, {}, { "${it.roundToInt()}%" })
}

@Composable
private fun Swatch(argb: Long) {
    Box(Modifier.size(14.dp).background(Color(argb.toInt()), RoundedCornerShape(3.dp))
        .border(1.dp, Color(0x33000000), RoundedCornerShape(3.dp)))
}
