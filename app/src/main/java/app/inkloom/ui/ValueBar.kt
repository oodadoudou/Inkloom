package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.FillBar
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

private const val STEP_REPEAT_MILLIS = 90L

/**
 * The value bar: the whole bar is the control. Drag anywhere along it (move away from it while
 * dragging for finer steps), the value is printed inside, and a tap opens typing. [format] writes the
 * value as shown; typed text is read back by [parse]. With a [step], a long press on either end of the
 * bar steps the value down or up for as long as it is held, and accessibility offers the same steps.
 * [onCancel] runs when the system cancels a gesture; by default that finishes it like a lift.
 * [trailing] sits beside the bar, inside [modifier]'s bounds.
 */
@Composable
internal fun ValueBar(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    format: (Float) -> String = { "${it.toInt()}" },
    onChangeFinished: () -> Unit = {},
    height: Dp = 32.dp,
    /** Where [value] sits along the bar (0..1), and back; linear by default. */
    toFraction: (Float) -> Float = { ValueBarMath.fraction(it, range) },
    fromFraction: (Float) -> Float = { range.start + it * (range.endInclusive - range.start) },
    step: Float? = null,
    parse: (String) -> Float? = { ValueBarMath.parsed(it, range) },
    onCancel: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    if (trailing == null) {
        ValueBarTrack(label, value, range, onValueChange, modifier, format, onChangeFinished, height, toFraction, fromFraction, step, parse, onCancel)
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        ValueBarTrack(label, value, range, onValueChange, Modifier.weight(1f), format, onChangeFinished, height, toFraction, fromFraction, step, parse, onCancel)
        Spacer(Modifier.width(4.dp))
        trailing()
    }
}

@Composable
private fun ValueBarTrack(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier,
    format: (Float) -> String,
    onChangeFinished: () -> Unit,
    height: Dp,
    toFraction: (Float) -> Float,
    fromFraction: (Float) -> Float,
    step: Float?,
    parse: (String) -> Float?,
    onCancel: (() -> Unit)?,
) {
    val position by rememberUpdatedState(toFraction)
    val valueAt by rememberUpdatedState(fromFraction)
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onChangeFinished)
    val cancelled by rememberUpdatedState(onCancel ?: onChangeFinished)
    val stepSize by rememberUpdatedState(step)
    var editing by remember { mutableStateOf(false) }
    val fineUnit = with(LocalDensity.current) { 48.dp.toPx() }
    val endZone = with(LocalDensity.current) { 24.dp.toPx() }
    val shape = RoundedCornerShape(8.dp)
    val decrease = tr("Decrease", "减小")
    val increase = tr("Increase", "增大")
    fun stepBy(by: Int): Boolean {
        val size = stepSize ?: return false
        change(ValueBarMath.stepped(current, range, size, by)); finished(); return true
    }
    Box(
        modifier
            .height(height)
            .clip(shape)
            .background(Field)
            .border(1.dp, OutlineSoft, shape)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                // One accessible change is a whole gesture, so it also finishes.
                setProgress { target -> change(target.coerceIn(range.start, range.endInclusive)); finished(); true }
                if (step != null) customActions = listOf(
                    CustomAccessibilityAction(decrease) { stepBy(-1) },
                    CustomAccessibilityAction(increase) { stepBy(1) },
                )
            }
            .pointerInput(range) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val end = when {
                        stepSize == null -> 0
                        down.position.x <= endZone.coerceAtMost(size.width / 4f) -> -1
                        down.position.x >= size.width - endZone.coerceAtMost(size.width / 4f) -> 1
                        else -> 0
                    }
                    val outcome = trackGesture(down, end, fineUnit, position(current), viewConfiguration.touchSlop,
                        viewConfiguration.longPressTimeoutMillis, onDrag = { change(valueAt(it).coerceIn(range.start, range.endInclusive)) },
                        onStep = { by -> stepSize?.let { change(ValueBarMath.stepped(current, range, it, by)) } })
                    when (outcome) {
                        BarGesture.TAP -> editing = true
                        BarGesture.CHANGED -> finished()
                        BarGesture.CANCELLED -> cancelled()
                        BarGesture.IGNORED -> Unit
                    }
                }
            },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(toFraction(value).coerceIn(0f, 1f)).background(FillBar))
        if (editing) ValueBarTyping(label, format(value), onDone = { text ->
            parse((if (format is BrushLength) DisplayUnits.typedBrush(text, format(value)) else DisplayUnits.typed(text, format(value))))?.let { change(it.coerceIn(range.start, range.endInclusive)); finished() }
            editing = false
        })
        else Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MutedInk, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Text(format(value), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

private enum class BarGesture { TAP, CHANGED, CANCELLED, IGNORED }

/**
 * One gesture on the bar. A drag past touch slop changes the value along the bar; a press held on an
 * [end] (-1 or 1) past the long-press timeout steps instead, repeating until released. A system
 * cancel arrives as a lift that is already consumed.
 */
private suspend fun AwaitPointerEventScope.trackGesture(
    down: PointerInputChange,
    end: Int,
    fineUnit: Float,
    startFraction: Float,
    slop: Float,
    longPressMillis: Long,
    onDrag: (Float) -> Unit,
    onStep: (Int) -> Unit,
): BarGesture {
    var moved = false
    var stepping = false
    var travelled = 0f
    var latest = startFraction
    var lastTime = down.uptimeMillis
    while (true) {
        val wait = when {
            stepping -> STEP_REPEAT_MILLIS
            end != 0 && !moved -> (down.uptimeMillis + longPressMillis - lastTime).coerceAtLeast(1L)
            else -> null
        }
        val event: PointerEvent? = if (wait == null) awaitPointerEvent() else withTimeoutOrNull(wait) { awaitPointerEvent() }
        if (event == null) {
            stepping = true
            onStep(end)
            continue
        }
        val pointer = event.changes.firstOrNull { it.id == down.id } ?: return if (moved || stepping) BarGesture.CHANGED else BarGesture.IGNORED
        lastTime = pointer.uptimeMillis
        if (!pointer.pressed) {
            val active = moved || stepping
            return when {
                pointer.isConsumed -> if (active) BarGesture.CANCELLED else BarGesture.IGNORED
                active -> BarGesture.CHANGED
                else -> BarGesture.TAP
            }
        }
        if (stepping) { pointer.consume(); continue }
        val delta = pointer.positionChange()
        travelled += kotlin.math.abs(delta.x) + kotlin.math.abs(delta.y)
        if (!moved && travelled < slop) continue
        moved = true
        val away = when {
            pointer.position.y < 0f -> -pointer.position.y
            pointer.position.y > size.height -> pointer.position.y - size.height
            else -> 0f
        }
        latest = ValueBarMath.draggedFraction(latest, delta.x, size.width.toFloat(), away, fineUnit)
        onDrag(latest)
        pointer.consume()
    }
}

@Composable
private fun ValueBarTyping(label: String, shown: String, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(ValueBarMath.editable(shown)) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BasicTextField(
        text, { text = it.take(12) },
        Modifier.fillMaxSize().padding(horizontal = 10.dp).focusRequester(focus)
            .semantics { contentDescription = "$label input" },
        singleLine = true,
        textStyle = TextStyle(color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End),
        cursorBrush = SolidColor(Ink),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone(text) }),
        decorationBox = { inner -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) { inner() } },
    )
}
