package app.inkloom.ui

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import app.inkloom.color.ColorChannel
import app.inkloom.color.ColorSliderMode
import app.inkloom.color.ColorSliders
import app.inkloom.color.ColorSpaces
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer

private val ControlShape = RoundedCornerShape(8.dp)
private const val MODE_KEY = "sliderMode"

/**
 * CSP's Color Slider palette: RGB, HSV, CMYK or Lab sliders whose tracks show the colour each
 * position makes, a typed value beside each, and the hex code. Dragging previews; lifting commits.
 */
@Composable
internal fun ColorSliderPanel(color: Int, onColorPreview: (Int) -> Unit, onColorCommit: (Int) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("inkloom_color_palette", Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(savedMode(preferences.getString(MODE_KEY, null))) }
    var values by remember { mutableStateOf(ColorSliders.values(mode, color)) }
    var shown by remember { mutableStateOf(color) }
    LaunchedEffect(color, mode) { if (color != shown || values.size != ColorSliders.channels(mode).size) { values = ColorSliders.synced(mode, values, color); shown = color } }
    val alpha = ColorSpaces.alpha(color)
    fun change(next: List<Float>, commit: Boolean) {
        values = next
        val argb = ColorSliders.color(mode, next, alpha)
        shown = argb
        if (commit) onColorCommit(argb) else onColorPreview(argb)
    }
    Column(modifier.fillMaxWidth().background(Paper).padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ColorSliderTabs(mode) { next ->
            mode = next; values = ColorSliders.values(next, shown); preferences.edit { putString(MODE_KEY, next.name) }
        }
        ColorSliders.channels(mode).forEachIndexed { index, channel ->
            ColorChannelRow(channel, values[index], ColorSliders.track(mode, values, index),
                onValue = { change(ColorSliders.with(mode, values, index, it), commit = false) },
                onFinished = { change(values, commit = true) },
                onTyped = { change(ColorSliders.with(mode, values, index, it), commit = true) })
        }
        HexRow(shown) { typed -> ColorSpaces.parseHex(typed, alpha)?.let { change(ColorSliders.values(mode, it), commit = true) } }
    }
}

private fun savedMode(name: String?): ColorSliderMode = ColorSliderMode.entries.firstOrNull { it.name == name } ?: ColorSliderMode.RGB

@Composable
private fun ColorSliderTabs(mode: ColorSliderMode, onMode: (ColorSliderMode) -> Unit) {
    Row(Modifier.fillMaxWidth().height(28.dp).clip(ControlShape).border(1.dp, OutlineSoft, ControlShape)) {
        ColorSliderMode.entries.forEach { entry ->
            val label = when (entry) { ColorSliderMode.LAB -> "Lab"; else -> entry.name }
            Box(Modifier.weight(1f).fillMaxSize().background(if (entry == mode) SageContainer else Color.Transparent)
                .clickable { onMode(entry) }.semantics { selected = entry == mode }, contentAlignment = Alignment.Center) {
                Text(label, color = if (entry == mode) Ink else MutedInk, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ColorChannelRow(channel: ColorChannel, value: Float, track: List<Int>, onValue: (Float) -> Unit, onFinished: () -> Unit, onTyped: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(channel.name, Modifier.width(16.dp), color = MutedInk, fontSize = 12.sp)
        GradientTrack(channel, value, track, onValue, onFinished, Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
        BoxedNumberField(ColorSliders.format(value), "${channel.name} value", Modifier.width(48.dp)) { text ->
            text.trim().toFloatOrNull()?.takeIf { it.isFinite() }?.let { onTyped(channel.clamp(it)) }
        }
    }
}

@Composable
private fun GradientTrack(channel: ColorChannel, value: Float, track: List<Int>, onValue: (Float) -> Unit, onFinished: () -> Unit, modifier: Modifier) {
    val change by rememberUpdatedState(onValue)
    val finish by rememberUpdatedState(onFinished)
    val description = "${channel.name} slider"
    val brush = remember(track) { Brush.horizontalGradient(track.map { Color(it) }) }
    Canvas(modifier.height(24.dp).clip(ControlShape).border(1.dp, OutlineSoft, ControlShape)
        .semantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(value, channel.range)
            setProgress { target -> change(channel.clamp(target)); finish(); true }
        }
        .pointerInput(channel) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                change(channel.at(trackFraction(down.position.x, size.width)))
                while (true) {
                    val event = awaitPointerEvent()
                    val drag = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!drag.pressed) break
                    drag.consume()
                    change(channel.at(trackFraction(drag.position.x, size.width)))
                }
                finish()
            }
        }) {
        drawRect(brush)
        val x = channel.fraction(value) * size.width
        drawLine(Ink, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
        drawLine(Paper, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
    }
}

/** The track position of pixel [x]: its first and last pixels reach the ends of the range. */
private fun trackFraction(x: Float, width: Int): Float = x / (width - 1).coerceAtLeast(1)

@Composable
private fun HexRow(color: Int, onHex: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("#", Modifier.width(16.dp), color = MutedInk, fontSize = 12.sp)
        BoxedNumberField(ColorSpaces.hex(color), "Hex", Modifier.width(84.dp), KeyboardType.Ascii, onHex)
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(40.dp, 24.dp).clip(ControlShape).background(Color(color)).border(1.dp, OutlineSoft, ControlShape))
    }
}
