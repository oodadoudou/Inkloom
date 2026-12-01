package app.inkloom.ui

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.inkloom.settings.ModifierKeyAssignment
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

internal val MODIFIER_KEY_SIZE = 48.dp
private val MODIFIER_KEY_MARGIN = 14.dp
private val MenuShape = RoundedCornerShape(10.dp)

internal fun ModifierKeyAssignment.icon(): ImageVector = when (this) {
    ModifierKeyAssignment.SHIFT -> InkloomIcons.ModifierShift
    ModifierKeyAssignment.CTRL -> InkloomIcons.ModifierCtrl
    ModifierKeyAssignment.ALT -> InkloomIcons.ModifierAlt
    ModifierKeyAssignment.CTRL_ALT -> InkloomIcons.ModifierCtrlAlt
    ModifierKeyAssignment.SPACE -> InkloomIcons.ModifierSpace
    ModifierKeyAssignment.CTRL_SHIFT -> InkloomIcons.ModifierCtrlShift
    ModifierKeyAssignment.SHIFT_ALT -> InkloomIcons.ModifierShiftAlt
}

@Composable
internal fun ModifierKeyAssignment.label(): String = when (this) {
    ModifierKeyAssignment.SHIFT -> "Shift"
    ModifierKeyAssignment.CTRL -> "Ctrl"
    ModifierKeyAssignment.ALT -> "Alt"
    ModifierKeyAssignment.CTRL_ALT -> "Ctrl+Alt"
    ModifierKeyAssignment.SPACE -> tr("Space", "空格")
    ModifierKeyAssignment.CTRL_SHIFT -> "Ctrl+Shift"
    ModifierKeyAssignment.SHIFT_ALT -> "Shift+Alt"
}

/**
 * CSP's tablet modifier key: a round key floating over the canvas. Hold it while the pen draws,
 * tap it to latch for one contact, double-tap to lock; drag to move it, long-press for the menu.
 * [x] and [y] place it as fractions of the area ([areaWidthPx] × [areaHeightPx]) it floats in.
 */
@Composable
internal fun ModifierKeyButton(
    key: VirtualModifierKey,
    state: VirtualModifierState,
    assignment: ModifierKeyAssignment,
    x: Float,
    y: Float,
    areaWidthPx: Float,
    areaHeightPx: Float,
    onPlace: (Float, Float) -> Unit,
    onAssign: (ModifierKeyAssignment) -> Unit,
    onBounds: (RectF?) -> Unit,
    modifier: Modifier = Modifier,
    /** The floating key itself; off leaves only the edge keyboard. */
    floating: Boolean = true,
) {
    // CSP's Edge keyboard, beside (or instead of) the floating key.
    val preferences = LocalCanvasPreferences.current
    if (preferences.edgeKeyboard) EdgeKeyboard(key, preferences, Modifier.zIndex(2f))
    if (floating) FloatingModifierKey(key, state, assignment, x, y, areaWidthPx, areaHeightPx, onPlace, onAssign, onBounds, modifier)
    else DisposableEffect(Unit) { onBounds(null); onDispose { } }
}

@Composable
private fun FloatingModifierKey(
    key: VirtualModifierKey,
    state: VirtualModifierState,
    assignment: ModifierKeyAssignment,
    x: Float,
    y: Float,
    areaWidthPx: Float,
    areaHeightPx: Float,
    onPlace: (Float, Float) -> Unit,
    onAssign: (ModifierKeyAssignment) -> Unit,
    onBounds: (RectF?) -> Unit,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val margin = with(density) { MODIFIER_KEY_MARGIN.toPx() }
    val size = with(density) { MODIFIER_KEY_SIZE.toPx() }
    val travelX = (areaWidthPx - size - margin * 2f).coerceAtLeast(0f)
    val travelY = (areaHeightPx - size - margin * 2f).coerceAtLeast(0f)
    var dragX by remember(x) { mutableFloatStateOf(x) }
    var dragY by remember(y) { mutableFloatStateOf(y) }
    var menuOpen by remember { mutableStateOf(false) }
    val place by rememberUpdatedState(onPlace)
    val bounds by rememberUpdatedState(onBounds)
    DisposableEffect(key) { onDispose { key.cancelHold(); bounds(null) } }
    val filled = state.held || state.latch == ModifierLatch.LOCKED
    val once = !filled && state.latch == ModifierLatch.ONCE
    val name = assignment.label()
    Box(
        modifier
            .offset { IntOffset((margin + travelX * dragX).roundToInt(), (margin + travelY * dragY).roundToInt()) }
            .size(MODIFIER_KEY_SIZE)
            .onGloballyPositioned { bounds(it.boundsInWindow().run { RectF(left, top, right, bottom) }) }
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(if (filled) Ink else if (once) SageContainer else Paper)
            .border(if (filled || once) 2.dp else 1.dp, if (filled || once) Accent else OutlineSoft, CircleShape)
            .pointerInput(key, travelX, travelY) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    key.press()
                    var dragging = false
                    var lifted: PointerInputChange? = null
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) { change.consume(); lifted = change; break }
                            if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                dragging = true
                                key.cancelHold()
                            }
                            if (dragging) {
                                val delta = change.positionChange()
                                if (travelX > 0f) dragX = (dragX + delta.x / travelX).coerceIn(0f, 1f)
                                if (travelY > 0f) dragY = (dragY + delta.y / travelY).coerceIn(0f, 1f)
                            }
                            change.consume()
                        }
                    } catch (cancelled: CancellationException) {
                        key.cancelHold()
                        throw cancelled
                    }
                    val heldMillis = (lifted?.uptimeMillis ?: down.uptimeMillis) - down.uptimeMillis
                    val longPress = heldMillis >= viewConfiguration.longPressTimeoutMillis
                    when {
                        dragging -> place(dragX, dragY)
                        lifted == null -> key.cancelHold()
                        // The menu waits for the finger to lift, so a long hold before the pen lands
                        // still works as a hold.
                        longPress && !key.state.usedWhileHeld -> { key.cancelHold(); menuOpen = true }
                        else -> key.release(tap = !longPress)
                    }
                }
            }
            .semantics { contentDescription = name; selected = state.active },
        contentAlignment = Alignment.Center,
    ) {
        Icon(assignment.icon(), null, Modifier.size(22.dp), tint = if (filled) Paper else Ink)
        DropdownMenu(menuOpen, { menuOpen = false }, shape = MenuShape) {
            ModifierKeyAssignment.entries.forEach { choice ->
                StudioMenuItem(
                    text = { Text(choice.label()) },
                    leadingIcon = { Icon(choice.icon(), null) },
                    trailingIcon = { if (choice == assignment) Icon(InkloomIcons.Check, null) },
                    onClick = { menuOpen = false; onAssign(choice) },
                )
            }
        }
    }
}
