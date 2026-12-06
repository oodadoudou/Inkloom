package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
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
import app.inkloom.document.canClipToBelow
import app.inkloom.document.isPaintSurfaceLayer
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** What the property bar's switches do to the current layer. */
internal class LayerPropertyToggles(
    val onClip: () -> Unit,
    val onReference: () -> Unit,
    val onDraft: () -> Unit,
    val onLock: () -> Unit,
    val onAlphaLock: () -> Unit,
    val onLayerColor: () -> Unit,
)

/**
 * The second row of CSP's Layer Properties bar: Clip to layer below, Set as reference layer, Set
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

@Composable
private fun LayerToggle(icon: ImageVector, description: String, enabled: Boolean, on: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (on) SageContainer else Color.Transparent),
        enabled = enabled) {
        Icon(icon, description, Modifier.size(18.dp), tint = if (!enabled) MutedInk.copy(alpha = .35f) else if (on) Ink else MutedInk)
    }
}

/** Change layer color: always on the bar; the swatch is the colour the layer shows in. */
@Composable
private fun LayerColorToggle(layer: InkLayer?, enabled: Boolean, language: UiLanguage, onClick: () -> Unit) {
    val on = layer?.colorReplacement != null
    val swatch = Color((layer?.colorReplacement ?: DEFAULT_LAYER_COLOR).darkArgb.toInt())
    val description = language.text("Layer color", "图层颜色")
    IconButton(onClick, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (on) SageContainer else Color.Transparent)
        .semantics { contentDescription = description }, enabled = enabled) {
        Box(Modifier.size(14.dp).background(if (enabled) swatch else swatch.copy(alpha = .35f), RoundedCornerShape(3.dp))
            .border(1.dp, if (on) Ink else OutlineSoft, RoundedCornerShape(3.dp)))
    }
}
