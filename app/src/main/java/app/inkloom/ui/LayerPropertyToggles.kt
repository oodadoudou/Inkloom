package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.DEFAULT_LAYER_COLOR
import app.inkloom.document.InkLayer
import app.inkloom.document.LayerRole
import app.inkloom.document.LayerSwitches
import app.inkloom.document.canHavePropertyEffects
import app.inkloom.document.propertyEffects
import app.inkloom.document.canClipToBelow
import app.inkloom.document.isPaintSurfaceLayer
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer
import kotlin.math.roundToInt

/** What the property bar's switches do to the current layer. */
internal class LayerPropertyToggles(
    val onClip: () -> Unit,
    val onReference: () -> Unit,
    val onDraft: () -> Unit,
    val onLock: () -> Unit,
    val onAlphaLock: () -> Unit,
    val onLayerColor: () -> Unit,
    /** Layer effects (texture, watercolor edge): each change is one undoable step. */
    val onEffects: (app.inkloom.document.LayerPropertyEffects) -> Unit = {},
)

/**
 * The second row of the Layer Properties bar: Clip to layer below, Set as reference layer, Set
 * as draft layer, Lock layer, Lock transparent pixels and Change layer color, each a switch.
 */
@Composable
internal fun LayerPropertyToggleRow(layer: InkLayer?, editable: Boolean, language: UiLanguage, toggles: LayerPropertyToggles) {
    val paint = layer?.isPaintSurfaceLayer() == true
    val lockable = layer != null && layer.role != LayerRole.BACKGROUND
    Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        LayerToggle(InkloomIcons.Cut, language.text("Toggle clipping", "切换剪贴"),
            editable && layer?.canClipToBelow() == true, layer?.clippedToBelow == true, toggles.onClip)
        LayerToggle(InkloomIcons.Bulb, language.text("Set as reference layer", "设为参照图层"),
            editable, layer?.reference == true, toggles.onReference)
        LayerToggle(InkloomIcons.Pencil, language.text("Set as draft layer", "设为草稿图层"),
            editable, layer?.draft == true, toggles.onDraft)
        LayerToggle(InkloomIcons.Lock, language.text("Toggle layer lock", "切换图层锁定"),
            lockable, layer?.locked == true, toggles.onLock)
        LayerToggle(InkloomIcons.GridDense, language.text("Lock transparent pixels", "锁定透明像素"),
            editable && paint, layer?.alphaLock == true, toggles.onAlphaLock)
        LayerColorToggle(layer, editable && paint, language, toggles.onLayerColor)
    }
}

/**
 * The switches as a narrow column shows them: lock layer, draft and layer color as icons, then
 * Clip to layer below, Lock transparent pixels and Use as selection source as labelled rows, each
 * a switch of the current layer.
 */
@Composable
internal fun LayerSwitchRows(layer: InkLayer?, editable: Boolean, language: UiLanguage, toggles: LayerPropertyToggles) {
    val paint = layer?.isPaintSurfaceLayer() == true
    val lockable = layer != null && layer.role != LayerRole.BACKGROUND
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        Row(Modifier.fillMaxWidth().height(PanelMetrics.LayerSwitchRowHeight + 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(language.text("Lock", "锁定"), Modifier.padding(end = 4.dp), fontSize = 11.sp, color = MutedInk)
            LayerToggle(InkloomIcons.Lock, language.text("Toggle layer lock", "切换图层锁定"),
                lockable, layer?.locked == true, toggles.onLock, size = PanelMetrics.LayerSwitchRowHeight)
            LayerToggle(InkloomIcons.Pencil, language.text("Set as draft layer", "设为草稿图层"),
                editable, layer?.draft == true, toggles.onDraft, size = PanelMetrics.LayerSwitchRowHeight)
            LayerColorToggle(layer, editable && paint, language, toggles.onLayerColor, size = PanelMetrics.LayerSwitchRowHeight)
        }
        LayerSwitchRow(language.text("Clip to layer below", "剪贴到下方图层"),
            editable && layer?.canClipToBelow() == true, layer?.clippedToBelow == true, toggles.onClip)
        LayerSwitchRow(language.text("Lock transparent pixels", "锁定不透明度"),
            editable && paint, layer?.alphaLock == true, toggles.onAlphaLock)
        LayerSwitchRow(language.text("Use as selection source", "用作选区来源"),
            editable, layer?.reference == true, toggles.onReference)
    }
}

/** One labelled switch: a tick box and its name; the whole row takes the tap. */
@Composable
private fun LayerSwitchRow(label: String, enabled: Boolean, on: Boolean, onClick: () -> Unit) {
    val tint = if (!enabled) MutedInk.copy(alpha = .35f) else if (on) Ink else MutedInk
    Row(Modifier.fillMaxWidth().height(PanelMetrics.LayerSwitchRowHeight).clip(RoundedCornerShape(6.dp))
        .toggleable(on, enabled = enabled, role = Role.Checkbox) { onClick() }
        .semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically) {
        Icon(if (on) InkloomIcons.CheckBox else InkloomIcons.Square, null, Modifier.size(16.dp), tint = tint)
        Text(label, Modifier.padding(start = 5.dp), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (enabled) Ink else MutedInk.copy(alpha = .5f))
    }
}

@Composable
private fun LayerToggle(icon: ImageVector, description: String, enabled: Boolean, on: Boolean, onClick: () -> Unit,
                        size: androidx.compose.ui.unit.Dp = 30.dp) {
    IconButton(onClick, Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(if (on) SageContainer else Color.Transparent),
        enabled = enabled) {
        Icon(icon, description, Modifier.size(minOf(18.dp, size - 8.dp)), tint = if (!enabled) MutedInk.copy(alpha = .35f) else if (on) Ink else MutedInk)
    }
}

/** Change layer color: always on the bar; the swatch is the colour the layer shows in. */
@Composable
private fun LayerColorToggle(layer: InkLayer?, enabled: Boolean, language: UiLanguage, onClick: () -> Unit,
                             size: androidx.compose.ui.unit.Dp = 30.dp) {
    val on = layer?.colorReplacement != null
    val swatch = Color((layer?.colorReplacement ?: DEFAULT_LAYER_COLOR).darkArgb.toInt())
    val description = language.text("Layer color", "图层颜色")
    IconButton(onClick, Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(if (on) SageContainer else Color.Transparent)
        .semantics { contentDescription = description }, enabled = enabled) {
        Box(Modifier.size(14.dp).background(if (enabled) swatch else swatch.copy(alpha = .35f), RoundedCornerShape(3.dp))
            .border(1.dp, if (on) Ink else OutlineSoft, RoundedCornerShape(3.dp)))
    }
}

/**
 * Layer effects under the switches: Texture (paper grain over the layer) and Watercolor edge (the
 * rim of the layer's paint darkens), each a labelled switch; when on, its settings show below it as
 * value bars. Both are worked out when the page is shown or composited; the layer's pixels never change.
 */
@Composable
internal fun LayerEffectRows(layer: InkLayer?, editable: Boolean, language: UiLanguage,
                             onEffects: (app.inkloom.document.LayerPropertyEffects) -> Unit) {
    val effects = layer?.propertyEffects ?: app.inkloom.document.LayerPropertyEffects()
    val allowed = editable && layer?.canHavePropertyEffects() == true
    val paper = effects.paper
    val edge = effects.border as? app.inkloom.document.LayerBorderEffect.Watercolor
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        LayerSwitchRow(language.text("Texture", "纸纹"), allowed, paper != null) { onEffects(LayerSwitches.toggleTexture(effects)) }
        if (allowed && paper != null) {
            var strength by remember(paper) { mutableFloatStateOf(paper.strength) }
            var scale by remember(paper) { mutableFloatStateOf(paper.scalePercent) }
            var granulation by remember(paper) { mutableFloatStateOf(paper.granulation) }
            val commit = { onEffects(LayerSwitches.texture(effects, strength, scale, granulation)) }
            LayerEffectBar(language.text("Strength", "强度"), strength, 0f..1f, { strength = it }, commit) { "${(it * 100).roundToInt()}%" }
            LayerEffectBar(language.text("Scale", "缩放"), scale,
                app.inkloom.document.LayerPaperTexture.MIN_SCALE..app.inkloom.document.LayerPaperTexture.MAX_SCALE,
                { scale = it }, commit) { "${it.roundToInt()}%" }
            LayerEffectBar(language.text("Granulation", "颜料沉积"), granulation, 0f..1f, { granulation = it }, commit) { "${(it * 100).roundToInt()}%" }
        }
        LayerSwitchRow(language.text("Watercolor edge", "水彩边缘"), allowed, edge != null) { onEffects(LayerSwitches.toggleWatercolorEdge(effects)) }
        if (allowed && edge != null) {
            var width by remember(edge) { mutableFloatStateOf(edge.rangePx) }
            var strength by remember(edge) { mutableFloatStateOf(edge.darkness) }
            val commit = { onEffects(LayerSwitches.watercolorEdge(effects, width, strength)) }
            LayerEffectBar(language.text("Width", "宽度"), width, 1f..app.inkloom.document.LayerPropertyEffects.MAX_BORDER_PX,
                { width = it }, commit) { "${it.roundToInt()} px" }
            LayerEffectBar(language.text("Strength", "强度"), strength, 0f..1f, { strength = it }, commit) { "${(it * 100).roundToInt()}%" }
            Box(Modifier.padding(start = 15.dp)) {
                LayerSwitchRow(language.text("Vivid edge", "边缘颜色鲜艳"), allowed, edge.vivid) { onEffects(LayerSwitches.toggleVividEdge(effects)) }
            }
        }
    }
}

/** One effect setting, set in under its switch; the change is kept when the drag ends. */
@Composable
private fun LayerEffectBar(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onValue: (Float) -> Unit,
                           onFinished: () -> Unit, format: (Float) -> String) {
    PropertyBar(label, value, range, onValue, onFinished, format,
        modifier = Modifier.padding(start = 21.dp, top = 1.dp, bottom = 1.dp))
}
