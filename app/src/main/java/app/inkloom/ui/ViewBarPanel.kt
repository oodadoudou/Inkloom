package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.ViewportState
import app.inkloom.document.ViewportTransform
import app.inkloom.engine.v5.stroke.StabilizerLevel
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** What the view bar acts on: the editor's history, selection and view. */
internal class ViewBarHost(
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
    val onDeselect: () -> Unit,
    val onInvertSelection: () -> Unit,
    /** Deselect and Invert are greyed without a selection. */
    val hasSelection: Boolean,
    /** The selection's outline shows; the eye beside its commands hides it while the selection stays. */
    val selectionBorder: Boolean,
    val onSelectionBorder: () -> Unit,
    /** Null while the canvas has no size yet; the view buttons then stay disabled. */
    val target: NavigatorTarget?,
    val onViewport: (ViewportState) -> Unit,
    val onActualSize: () -> Unit,
    val onToggleMirror: () -> Unit,
    /** In the compact style the bar stands in for the editor's header: back to the library and the Actions menu. */
    val onBack: (() -> Unit)? = null,
    val onMenu: (() -> Unit)? = null,
    /** Offers that come and go with the editor's state, such as continuing a fill. */
    val trailing: (@Composable () -> Unit)? = null,
)

/**
 * View bar: one row along the top of the window with the controls a painter reaches for between
 * strokes: undo and redo, deselect and invert, zoom, view rotation, mirror and the stabilizer level.
 * Zoom and rotation show their values, as the navigator does.
 */
@Composable
internal fun ViewBarPanel(host: ViewBarHost) {
    val bridge = LocalEditorBridge.current
    val target = host.target
    val preferences = LocalCanvasPreferences.current
    fun zoomStep(zoomIn: Boolean) {
        val t = target ?: return
        val scale = t.steppedScale(preferences, zoomIn) ?: return
        host.onViewport(ViewportTransform.zoomAroundScreen(t.viewport, scale / t.viewport.scale.coerceAtLeast(.0001f), 0f, 0f, geometry = t.geometry))
    }
    fun rotate(degrees: Float) {
        val t = target ?: return
        host.onViewport(ViewportTransform.rotateBy(t.viewport, degrees, t.geometry))
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        host.onBack?.let { back ->
            ViewBarButton(InkloomIcons.Back, tr("Gallery", "图库"), onClick = back)
            ViewBarDivider()
        }
        ViewBarButton(InkloomIcons.Undo, tr("Undo", "撤销"), onClick = host.onUndo)
        ViewBarButton(InkloomIcons.Redo, tr("Redo", "重做"), onClick = host.onRedo)
        ViewBarDivider()
        ViewBarButton(InkloomIcons.Deselect, tr("Deselect", "取消选区"), enabled = host.hasSelection, onClick = host.onDeselect)
        ViewBarButton(InkloomIcons.Invert, tr("Invert selection", "反选"), enabled = host.hasSelection, onClick = host.onInvertSelection)
        ViewBarButton(if (host.selectionBorder) InkloomIcons.Eye else InkloomIcons.EyeOff, tr("Show selection outline", "显示选区边缘"),
            selected = host.selectionBorder, onClick = host.onSelectionBorder)
        ViewBarDivider()
        ViewBarButton(InkloomIcons.Minus, tr("Zoom out", "缩小"), enabled = target != null) { zoomStep(false) }
        ViewBarValue(target?.pixelPercent?.let { "${it.toInt()}%" } ?: "–", tr("Zoom", "缩放"), onClick = host.onActualSize)
        ViewBarButton(InkloomIcons.Plus, tr("Zoom in", "放大"), enabled = target != null) { zoomStep(true) }
        ViewBarDivider()
        ViewBarButton(InkloomIcons.Rotate, tr("Rotate view left", "视图向左旋转"), enabled = target != null, mirrored = true) { rotate(-ROTATION_STEP) }
        ViewBarValue(target?.let { "${it.viewport.rotationDegrees.toInt()}°" } ?: "–", tr("Reset rotation", "重置旋转")) {
            target?.let { host.onViewport(ViewportTransform.resetRotation(it.viewport, it.geometry)) }
        }
        ViewBarButton(InkloomIcons.Rotate, tr("Rotate view right", "视图向右旋转"), enabled = target != null) { rotate(ROTATION_STEP) }
        ViewBarButton(InkloomIcons.Flip, tr("Flip view horizontally", "左右翻转视图"), enabled = target != null,
            selected = target?.viewport?.mirrored == true, onClick = host.onToggleMirror)
        ViewBarDivider()
        if (bridge != null) {
            val level = bridge.appSettings.stabilizerLevel
            StabilizerLevelPicker(level) { next -> bridge.changeSettings { it.copy(stabilizerLevel = next) } }
        }
        host.trailing?.invoke()
        host.onMenu?.let { menu ->
            ViewBarDivider()
            ViewBarButton(InkloomIcons.More, tr("Actions", "操作"), onClick = menu)
        }
    }
}

/** The stabilizer level as the bar shows it: its label, and a list of every level on a tap. */
@Composable
internal fun StabilizerLevelPicker(level: Int, onLevel: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val title = tr("Stabilizer", "手抖修正")
    Box {
        Row(Modifier.height(TILE).clip(RoundedCornerShape(8.dp)).clickable { open = true }.padding(horizontal = 8.dp)
            .semantics { contentDescription = "$title ${StabilizerLevel.label(level)}" }, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = MutedInk, fontSize = 12.sp)
            Spacer(Modifier.width(6.dp))
            Text(StabilizerLevel.label(level), Modifier.widthIn(min = 24.dp), color = Ink, fontSize = 13.sp, textAlign = TextAlign.Center)
            Icon(InkloomIcons.ChevronDown, null, Modifier.size(16.dp), tint = MutedInk)
        }
        DropdownMenu(open, { open = false }) {
            StabilizerLevel.all.forEach { candidate ->
                StudioMenuItem(text = { Text(StabilizerLevel.label(candidate), color = if (candidate == level) Ink else MutedInk) },
                    onClick = { open = false; onLevel(candidate) })
            }
        }
    }
}

@Composable
private fun ViewBarButton(icon: ImageVector, label: String, enabled: Boolean = true, selected: Boolean = false,
                          mirrored: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(TILE).clip(RoundedCornerShape(8.dp)).background(if (selected) SageContainer else Color.Transparent)
        .clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(19.dp).graphicsLayer { if (mirrored) scaleX = -1f }, tint = if (enabled) Ink else MutedInk)
    }
}

/** A value between its step buttons; a tap resets it. */
@Composable
private fun ViewBarValue(value: String, label: String, onClick: () -> Unit) {
    Box(Modifier.height(TILE).widthIn(min = 52.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Text(value, color = Ink, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun ViewBarDivider() = Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp).background(OutlineSoft))

/** A pen-sized button that still fits the 36 dp bar (about 6.7 mm on a 14" tablet). */
private val TILE = PanelMetrics.BarButton
/** One tap on a rotate button turns the view this far. */
private const val ROTATION_STEP = 15f
