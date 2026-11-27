package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerPropertyEffects
import app.inkloom.document.LayerTextureOverlay
import app.inkloom.document.LayerToneEffect
import kotlin.math.roundToInt

/** CSP Layer property: border effect, tone and expression colour, applied as one undo step. */
@Composable
internal fun LayerPropertyDialog(initial: LayerPropertyEffects, onDismiss: () -> Unit, allowTexture: Boolean = true,
    onApply: (LayerPropertyEffects) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    var pickingColor by remember { mutableStateOf(false) }
    val language = LocalUiLanguage.current
    val edge = value.border as? LayerBorderEffect.Edge
    if (pickingColor && edge != null) StandardColorPickerDialog(edge.colorArgb.toInt(), language,
        onConfirm = { value = value.copy(border = edge.copy(colorArgb = it.toLong() and 0xFFFFFFFFL)); pickingColor = false },
        onDismiss = { pickingColor = false })
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Layer property", "图层属性")) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BorderControls(value.border, { value = value.copy(border = it) }, onPickColor = { pickingColor = true })
            HorizontalDivider()
            ToneControls(value.tone) { value = value.copy(tone = it) }
            HorizontalDivider()
            ExpressionControls(value.expression) { value = value.copy(expression = it) }
            if (allowTexture) {
                HorizontalDivider()
                TextureOverlayControls(value.texture) { value = value.copy(texture = it) }
            }
        }
    }, confirmButton = { TextButton({ onApply(value) }) { Text(tr("Apply", "应用")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun BorderControls(border: LayerBorderEffect?, onChange: (LayerBorderEffect?) -> Unit, onPickColor: () -> Unit) {
    val max = LayerPropertyEffects.MAX_BORDER_PX
    val selected = when (border) { null -> 0; is LayerBorderEffect.Edge -> 1; is LayerBorderEffect.Watercolor -> 2 }
    StudioSegmented(listOf(tr("Off", "无"), tr("Edge", "边缘"), tr("Watercolor", "水彩边界")), selected, {
        onChange(when (it) { 1 -> border as? LayerBorderEffect.Edge ?: LayerBorderEffect.Edge()
            2 -> border as? LayerBorderEffect.Watercolor ?: LayerBorderEffect.Watercolor(); else -> null })
    }, label = tr("Border", "边界效果"))
    when (border) {
        is LayerBorderEffect.Edge -> {
            StudioSliderRow(tr("Width", "宽度"), border.widthPx, 1f..max, { onChange(border.copy(widthPx = it.roundToInt().toFloat())) }, unit = "px")
            StudioButton("${tr("Color", "颜色")}…", onPickColor) {
                Box(Modifier.size(14.dp).background(Color(border.colorArgb.toInt())))
            }
        }
        is LayerBorderEffect.Watercolor -> {
            StudioSliderRow(tr("Range", "范围"), border.rangePx, 1f..max, { onChange(border.copy(rangePx = it.roundToInt().toFloat())) }, unit = "px")
            StudioSliderRow(tr("Opacity", "不透明度"), border.opacity * 100f, 0f..100f, { onChange(border.copy(opacity = it / 100f)) }, unit = "%")
            StudioSliderRow(tr("Darkness", "暗度"), border.darkness * 100f, 0f..100f, { onChange(border.copy(darkness = it / 100f)) }, unit = "%")
        }
        null -> Unit
    }
}

@Composable
private fun ToneControls(tone: LayerToneEffect?, onChange: (LayerToneEffect?) -> Unit) {
    StudioSegmented(listOf(tr("Off", "关"), tr("On", "开")), if (tone == null) 0 else 1,
        { onChange(if (it == 0) null else tone ?: LayerToneEffect()) }, label = tr("Tone", "网点"))
    if (tone == null) return
    StudioSliderRow(tr("Frequency", "网线数"), tone.linesPerInch, LayerPropertyEffects.MIN_LPI..LayerPropertyEffects.MAX_LPI,
        { onChange(tone.copy(linesPerInch = it.roundToInt().toFloat())) }, unit = "lpi")
    StudioSliderRow(tr("Angle", "角度"), tone.angleDegrees, -90f..90f, { onChange(tone.copy(angleDegrees = it.roundToInt().toFloat())) }, unit = "°")
    ToneDotOptions(ToneDotSettings(tone.dot, tone.offsetX, tone.offsetY, tone.noiseSize)) {
        onChange(tone.copy(dot = it.dot, offsetX = it.offsetX, offsetY = it.offsetY, noiseSize = it.noiseSize))
    }
}

@Composable
private fun ExpressionControls(expression: LayerExpressionColor?, onChange: (LayerExpressionColor?) -> Unit) {
    val selected = when (expression?.mode) { null -> 0; LayerExpressionMode.GRAY -> 1; LayerExpressionMode.MONOCHROME -> 2 }
    StudioSegmented(listOf(tr("Color", "彩色"), tr("Gray", "灰色"), tr("Mono", "黑白")), selected, {
        onChange(when (it) { 1 -> (expression ?: LayerExpressionColor()).copy(mode = LayerExpressionMode.GRAY)
            2 -> (expression ?: LayerExpressionColor()).copy(mode = LayerExpressionMode.MONOCHROME); else -> null })
    }, label = tr("Expression", "表现色"))
    if (expression?.mode != LayerExpressionMode.MONOCHROME) return
    StudioSliderRow(tr("Threshold", "阈值"), expression.threshold * 100f, 0f..100f, { onChange(expression.copy(threshold = it / 100f)) }, unit = "%")
    PropertyBar(tr("Alpha threshold", "透明度阈值"), expression.alphaThreshold * 100f, 0f..100f,
        { onChange(expression.copy(alphaThreshold = it / 100f)) }, {}, { "${it.roundToInt()}%" })
    PropertySwitch(tr("White", "白色"), expression.showWhite, { onChange(expression.copy(showWhite = it)) })
}

@Composable
private fun TextureOverlayControls(texture: LayerTextureOverlay?, onChange: (LayerTextureOverlay?) -> Unit) {
    PropertySwitch(tr("Texture overlay", "纹理合成"), texture != null, { onChange(if (it) texture ?: LayerTextureOverlay() else null) })
    if (texture == null) return
    PropertyBar(tr("Strength", "强度"), texture.strength * 100f, 0f..100f,
        { onChange(texture.copy(strength = it / 100f)) }, {}, { "${it.roundToInt()}%" })
}
