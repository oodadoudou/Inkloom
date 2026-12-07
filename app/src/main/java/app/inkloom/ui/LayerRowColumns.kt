package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.InkLayer
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.Paper

/** How a contact on a switch column ended before it became a stroke. */
private enum class ColumnContact { TAP, LONG_PRESS, STROKE }

/** Where a switch column sits in the root, kept across recompositions for its running gesture. */
private class ColumnOrigin { var y = 0f }

/** Waits for the contact to lift (a tap) or move past the touch slop (a stroke); null when it is gone. */
private suspend fun AwaitPointerEventScope.tapOrStroke(down: PointerInputChange): ColumnContact? {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return null
        if (!change.pressed) { change.consume(); return ColumnContact.TAP }
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) { change.consume(); return ColumnContact.STROKE }
    }
}

/**
 * A switch column of the layer list: a tap ([onTap], with whether Alt is held), a long press
 * ([onLongPress], the right click) or a stroke down the column, which [startStroke] turns into
 * one [LayerSwitchStroke] over the rows of [rows] (bounds in the root) it crosses. The stroke
 * holds the contact, so the list neither scrolls nor picks the row up while it lasts. The
 * callbacks are read through state by the caller, as the gesture outlives a composition.
 */
@Composable
private fun Modifier.layerSwitchColumn(
    rows: () -> Map<String, Rect>,
    onTap: (alt: Boolean) -> Unit,
    onLongPress: (() -> Unit)?,
    startStroke: () -> LayerSwitchStroke,
): Modifier {
    val origin = remember { ColumnOrigin() }
    val longPress = onLongPress != null
    return onGloballyPositioned { origin.y = it.boundsInRoot().top }.pointerInput(longPress) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val alt = currentEvent.keyboardModifiers.isAltPressed
            down.consume()
            val contact = if (longPress) {
                var gone = false
                (withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { tapOrStroke(down).also { gone = it == null } }
                    ?: ColumnContact.LONG_PRESS.takeUnless { gone }) ?: return@awaitEachGesture
            } else tapOrStroke(down) ?: return@awaitEachGesture
            when (contact) {
                ColumnContact.TAP -> onTap(alt)
                ColumnContact.LONG_PRESS -> onLongPress?.invoke()
                ColumnContact.STROKE -> {
                    val stroke = startStroke()
                    var lastY = origin.y + down.position.y
                    fun reach(y: Float) {
                        LayerSwitchStroke.rowsBetween(rows(), lastY, y).forEach(stroke::cross)
                        lastY = y
                    }
                    reach(origin.y + (currentEvent.changes.firstOrNull { it.id == down.id }?.position ?: down.position).y)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        reach(origin.y + change.position.y)
                    }
                }
            }
        }
    }
}

/** What a row's eye and select columns act on. */
internal class LayerSwitchColumns(
    val rows: () -> Map<String, Rect>,
    val layers: () -> List<InkLayer>,
    val onVisibility: (String) -> Unit,
    val onSolo: (String) -> Unit,
    val onSelect: (String) -> Unit,
    val selectionStroke: () -> LayerSwitchStroke,
)

/** The eye: tap shows or hides, Alt + tap hides all but the selected layers, a stroke sets every eye it crosses, a long press opens the visibility menu. */
@Composable
internal fun LayerEyeColumn(layer: InkLayer, columns: LayerSwitchColumns) {
    var menu by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(layer)
    val cols by rememberUpdatedState(columns)
    val description = tr("Show or hide layer", "显示或隐藏图层")
    val menuLabel = tr("Visibility menu", "可见性菜单")
    Box(Modifier.width(if (LocalCompactPanels.current) 24.dp else 30.dp).fillMaxHeight().background(Paper)
        .semantics {
            contentDescription = description
            onClick { cols.onVisibility(current.id); true }
            onLongClick(menuLabel) { cols.onSelect(current.id); menu = true; true }
        }
        .layerSwitchColumn({ cols.rows() },
            onTap = { alt -> if (alt) cols.onSolo(current.id) else cols.onVisibility(current.id) },
            onLongPress = { cols.onSelect(current.id); menu = true },
            startStroke = {
                LayerSwitchStroke({ id -> cols.layers().firstOrNull { it.id == id }?.visible == true }) { id, _ -> cols.onVisibility(id) }
            }), contentAlignment = Alignment.Center) {
        Icon(if (layer.visible) InkloomIcons.Eye else InkloomIcons.EyeOff, null, Modifier.size(18.dp), tint = MutedInk)
        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(10.dp)) {
            fun run(action: LayerVisibilityAction) {
                menu = false
                LayerVisibilityMenu.toggled(columns.layers(), current.id, action).forEach(columns.onVisibility)
            }
            StudioMenuItem(text = { Text(tr("Show/Hide this layer", "显示/隐藏此图层")) }, onClick = { run(LayerVisibilityAction.TOGGLE) })
            if (layer.parentId != null) StudioMenuItem(text = { Text(tr("Show this layer and parent folders", "显示此图层和上级文件夹")) },
                onClick = { run(LayerVisibilityAction.SHOW_WITH_PARENTS) })
            StudioMenuItem(text = { Text(tr("Show all other layers", "显示所有其他图层")) }, onClick = { run(LayerVisibilityAction.SHOW_OTHERS) })
            StudioMenuItem(text = { Text(tr("Hide all other layers", "隐藏所有其他图层")) }, onClick = { run(LayerVisibilityAction.HIDE_OTHERS) })
            StudioMenuItem(text = { Text(tr("Hide all except selected layers", "隐藏所选以外的图层")) },
                onClick = { menu = false; columns.onSolo(current.id) })
        }
    }
}

/** The select column: tap adds or removes the layer, a stroke picks or drops every layer it crosses. */
@Composable
internal fun LayerSelectColumn(layer: InkLayer, checked: Boolean, enabled: Boolean, onToggle: () -> Unit, columns: LayerSwitchColumns) {
    val toggle by rememberUpdatedState(onToggle)
    val cols by rememberUpdatedState(columns)
    val description = "${tr("Secondary selection", "图层多选")} ${layer.name}"
    Box(Modifier.width(28.dp).fillMaxHeight().background(Paper)
        .semantics { contentDescription = description; onClick { toggle(); true } }
        .layerSwitchColumn({ cols.rows() }, onTap = { toggle() }, onLongPress = null, startStroke = { cols.selectionStroke() }),
        contentAlignment = Alignment.Center) {
        Icon(if (checked) InkloomIcons.CheckBox else InkloomIcons.Square, null, Modifier.size(18.dp),
            tint = if (!enabled) MutedInk.copy(alpha = .35f) else if (checked) Ink else MutedInk)
    }
}

/** Fires [onDoubleTap] on a second tap close to the first, watching only, so the row's own tap still selects it. */
@Composable
internal fun Modifier.layerNameDoubleTap(onDoubleTap: () -> Unit): Modifier {
    val action by rememberUpdatedState(onDoubleTap)
    return pointerInput(Unit) {
    var lastUp = 0L
    var lastAt = Offset.Unspecified
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val up = waitForUpOrCancellation(PointerEventPass.Initial) ?: return@awaitEachGesture
        if (up.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) { lastUp = 0L; return@awaitEachGesture }
        val again = lastUp != 0L && down.uptimeMillis - lastUp <= viewConfiguration.doubleTapTimeoutMillis &&
            lastAt.isSpecified && (down.position - lastAt).getDistance() <= viewConfiguration.touchSlop * 4
        if (again) { lastUp = 0L; action() } else { lastUp = up.uptimeMillis; lastAt = up.position }
    }
    }
}

/** The layer's name as a field in place: Enter or leaving it keeps the name, Escape drops it. */
@Composable
internal fun LayerNameField(name: String, onDone: (String?) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(name, TextRange(0, name.length))) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onDone)
    fun finish(keep: Boolean) {
        if (finished) return
        finished = true
        done(value.text.trim().takeIf { keep && it.isNotEmpty() && it != name })
    }
    val description = tr("Layer name", "图层名称")
    BasicTextField(value, { value = it }, singleLine = true,
        textStyle = TextStyle(fontSize = 13.sp, color = Ink), cursorBrush = SolidColor(Ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { finish(true) }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
            .semantics { contentDescription = description }
            .onFocusChanged { state -> if (focused && !state.isFocused) finish(true); focused = state.isFocused }
            .onPreviewKeyEvent { event -> if (event.key == Key.Escape) { finish(false); true } else false }
            .border(1.dp, MutedInk, RoundedCornerShape(8.dp)).background(Field, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 3.dp))
    LaunchedEffect(Unit) { focus.requestFocus() }
}
