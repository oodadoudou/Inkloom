package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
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

/** The arithmetic of a value bar, apart from Compose so it can be tested. */
internal object ValueBarMath {
    /**
     * The value after a horizontal drag of [dx] px across a bar [width] px wide, the finger [away] px
     * above or below the bar. The whole range spans the bar; moving away from it makes each pixel count
     * for less (half at 48 dp away, a quarter at 144 dp), for fine adjustment, as Procreate's sliders do.
     */
    fun dragged(value: Float, range: ClosedFloatingPointRange<Float>, dx: Float, width: Float, away: Float, fineUnit: Float): Float {
        if (width <= 0f) return value
        val sensitivity = 1f / (1f + (kotlin.math.abs(away) / fineUnit.coerceAtLeast(1f)))
        return (value + dx / width * (range.endInclusive - range.start) * sensitivity).coerceIn(range.start, range.endInclusive)
    }

    /** The bar position (0..1) after a drag, by the same rule as [dragged] over a 0..1 range. */
    fun draggedFraction(fraction: Float, dx: Float, width: Float, away: Float, fineUnit: Float): Float =
        dragged(fraction, 0f..1f, dx, width, away, fineUnit)

    /** Bar position of [value] on a square-root curve, finer at the small end (brush sizes). */
    fun sqrtFraction(value: Float, range: ClosedFloatingPointRange<Float>): Float = kotlin.math.sqrt(fraction(value, range))

    /** The value at bar position [fraction] on a square-root curve. */
    fun sqrtValue(fraction: Float, range: ClosedFloatingPointRange<Float>): Float =
        range.start + fraction.coerceIn(0f, 1f).let { it * it } * (range.endInclusive - range.start)

    /** The filled fraction of the bar for [value]. */
    fun fraction(value: Float, range: ClosedFloatingPointRange<Float>): Float =
        if (range.endInclusive <= range.start) 0f else ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)

    /** A typed entry as a value in range, or null when it isn't a number. */
    fun parsed(text: String, range: ClosedFloatingPointRange<Float>): Float? =
        text.trim().removeSuffix("%").removeSuffix("px").trim().replace(',', '.').toFloatOrNull()?.coerceIn(range.start, range.endInclusive)
}

/**
 * The value bar: the whole bar is the control. Drag anywhere along it (move away from it while
 * dragging for finer steps), the value is printed inside, and a tap opens typing. [format] writes the
 * value as shown; typed text is read back as a plain number.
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
) {
    val position by rememberUpdatedState(toFraction)
    val valueAt by rememberUpdatedState(fromFraction)
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onChangeFinished)
    var editing by remember { mutableStateOf(false) }
    val fineUnit = with(LocalDensity.current) { 48.dp.toPx() }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .height(height)
            .clip(shape)
            .background(Field)
            .border(1.dp, OutlineSoft, shape)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                setProgress { target -> change(target.coerceIn(range.start, range.endInclusive)); true }
            }
            .pointerInput(range) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var moved = false
                    var latest = position(current)
                    val slop = viewConfiguration.touchSlop
                    var travelled = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!pointer.pressed) break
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
                        change(valueAt(latest).coerceIn(range.start, range.endInclusive))
                        pointer.consume()
                    }
                    if (moved) finished() else editing = true
                }
            },
    ) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(toFraction(value).coerceIn(0f, 1f)).background(FillBar))
        if (editing) {
            var text by remember { mutableStateOf(format(value).filter { it.isDigit() || it == '.' || it == '-' }) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            fun commit() {
                ValueBarMath.parsed(text, range)?.let { change(it); finished() }
                editing = false
            }
            BasicTextField(
                text, { text = it.take(12) },
                Modifier.fillMaxSize().padding(horizontal = 10.dp).focusRequester(focus)
                    .semantics { contentDescription = "$label input" },
                singleLine = true,
                textStyle = TextStyle(color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End),
                cursorBrush = SolidColor(Ink),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit() }),
                decorationBox = { inner -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) { inner() } },
            )
        } else Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MutedInk, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Text(format(value), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
