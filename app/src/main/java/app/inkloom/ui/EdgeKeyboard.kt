package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.ModifierKeyAssignment
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer
import kotlin.coroutines.cancellation.CancellationException

/** Whether the editor shows CSP's edge keyboard. */
internal fun edgeKeyboardOn(settings: AppSettings): Boolean = CanvasPreferences.decode(settings.canvasPreferences).edgeKeyboard

/** The modifier keys CSP's edge keyboard carries. */
internal val EDGE_MODIFIER_KEYS = listOf(ModifierKeyAssignment.SHIFT, ModifierKeyAssignment.CTRL, ModifierKeyAssignment.ALT, ModifierKeyAssignment.SPACE)

private val KeyShape = RoundedCornerShape(8.dp)

/**
 * CSP's Edge keyboard: a tab on the screen edge opens a column of Shift, Ctrl, Alt and Space (held,
 * tapped to latch for one contact, or double-tapped to lock, like the floating key) and the touch keys,
 * which run their commands. The canvas reads the keys through [host]'s companions.
 */
@Composable
internal fun EdgeKeyboard(host: VirtualModifierKey, preferences: CanvasPreferences, modifier: Modifier = Modifier) {
    val keys = remember { EDGE_MODIFIER_KEYS.associateWith { VirtualModifierKey().apply { assignment = it } } }
    val states = remember { mutableStateMapOf<ModifierKeyAssignment, VirtualModifierState>() }
    var open by remember { mutableStateOf(false) }
    DisposableEffect(host) {
        keys.forEach { (assignment, key) ->
            key.onChanged = { states[assignment] = it }
            // Space is not a modifier: it goes out the way the floating key's does.
            key.onSpace = { pressed -> host.onSpace(pressed) }
        }
        host.companions = keys.values.toList()
        onDispose { keys.values.forEach { it.reset() }; host.companions = emptyList() }
    }
    val bridge = LocalEditorBridge.current
    val language = LocalUiLanguage.current
    val tabName = tr("Edge keyboard", "边缘键盘")
    Box(modifier.fillMaxSize()) {
        Row(Modifier.align(if (preferences.edgeKeyboardRight) Alignment.CenterEnd else Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            val tab = @Composable {
                Box(Modifier.size(16.dp, 56.dp).clip(KeyShape).background(Paper).border(1.dp, OutlineSoft, KeyShape)
                    .clickable { open = !open }.semantics { contentDescription = tabName },
                    contentAlignment = Alignment.Center) {
                    Icon(if (open == preferences.edgeKeyboardRight) InkloomIcons.ChevronLeft else InkloomIcons.ChevronRight, null, Modifier.size(14.dp), tint = Ink)
                }
            }
            if (preferences.edgeKeyboardRight) tab()
            if (open) Column(Modifier.padding(horizontal = 4.dp).shadow(4.dp, KeyShape).clip(KeyShape).background(Paper).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                keys.forEach { (assignment, key) -> EdgeModifierKey(key, states[assignment] ?: VirtualModifierState(), assignment) }
                preferences.edgeTouchKeys.mapNotNull { CommandCatalog.find(it) }.forEach { spec ->
                    val enabled = bridge?.commandHost?.registry?.isEnabled(spec.id) == true
                    Box(Modifier.size(44.dp).clip(KeyShape).background(Paper).border(1.dp, OutlineSoft, KeyShape)
                        .clickable(enabled = enabled) { bridge?.commandHost?.registry?.run(spec.id) }
                        .semantics { contentDescription = commandLabel(spec, AppSettings(), language) }, contentAlignment = Alignment.Center) {
                        Icon(commandIcon(spec), null, Modifier.size(20.dp), tint = if (enabled) Ink else OutlineSoft)
                    }
                }
            }
            if (!preferences.edgeKeyboardRight) tab()
        }
    }
}

/** One modifier key of the edge keyboard: hold, tap to latch, double-tap to lock. */
@Composable
private fun EdgeModifierKey(key: VirtualModifierKey, state: VirtualModifierState, assignment: ModifierKeyAssignment) {
    val filled = state.held || state.latch == ModifierLatch.LOCKED
    val once = !filled && state.latch == ModifierLatch.ONCE
    val name = assignment.label()
    Box(Modifier.size(44.dp).clip(KeyShape).background(if (filled) Ink else if (once) SageContainer else Paper)
        .border(if (filled || once) 2.dp else 1.dp, if (filled || once) Accent else OutlineSoft, KeyShape)
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                key.press()
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) {
                            key.release(tap = change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis)
                            return@awaitEachGesture
                        }
                    }
                    key.cancelHold()
                } catch (cancelled: CancellationException) { key.cancelHold(); throw cancelled }
            }
        }
        .semantics { contentDescription = name; selected = state.active }, contentAlignment = Alignment.Center) {
        Icon(assignment.icon(), null, Modifier.size(20.dp), tint = if (filled) Paper else Ink)
    }
}

/** The touch keys the edge keyboard can carry, in the order they are offered. */
internal val EDGE_TOUCH_KEY_CHOICES = listOf("UNDO", "REDO", "DESELECT", "SELECT_ALL", "CUT_SELECTION", "COPY_SELECTION", "PASTE_SELECTION",
    "DELETE_SELECTION", "NEW_LAYER", "ZOOM_IN", "ZOOM_OUT", "FIT_PAGE", "FLIP_VIEW_HORIZONTAL")

/** Settings > Pen buttons: the edge keyboard, its side and its touch keys. */
internal fun androidx.compose.foundation.lazy.LazyListScope.edgeKeyboardItems(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val look = CanvasPreferences.decode(settings.canvasPreferences)
    fun change(next: CanvasPreferences) = onChange(settings.copy(canvasPreferences = next.encode()))
    item { SettingSwitch(settings.language.text("Edge keyboard", "边缘键盘"), look.edgeKeyboard) { change(look.copy(edgeKeyboard = it)) } }
    if (!look.edgeKeyboard) return
    item {
        StudioSegmented(listOf(settings.language.text("Left", "左"), settings.language.text("Right", "右")), if (look.edgeKeyboardRight) 1 else 0,
            { change(look.copy(edgeKeyboardRight = it == 1)) }, label = settings.language.text("Side", "位置"))
    }
    item {
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            EDGE_TOUCH_KEY_CHOICES.mapNotNull { CommandCatalog.find(it) }.forEach { spec ->
                val on = spec.id in look.edgeTouchKeys
                StudioFilterChip(on, { change(look.copy(edgeTouchKeys = if (on) look.edgeTouchKeys - spec.id else look.edgeTouchKeys + spec.id)) },
                    label = { androidx.compose.material3.Text(commandLabel(spec, settings, settings.language)) },
                    leadingIcon = { Icon(commandIcon(spec), null, Modifier.size(16.dp)) })
            }
        }
    }
}
