package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * CSP's Graph Editor for one keyframed value: the value over the frames as the keys' interpolation
 * makes it (Hold as steps, Linear as straight lines, Smooth as curves), each key a point. Dragging a
 * point moves its key to another frame (sideways) and changes its value (up and down).
 */
@Composable
internal fun KeyframeGraph(label: String, frames: Int, keys: List<Pair<Int, Float>>, sample: (Int) -> Float,
                           curves: Map<Int, List<Float>?> = emptyMap(), onCurve: (Int, List<Float>) -> Unit = { _, _ -> },
                           onMove: (from: Int, to: Int, value: Float) -> Unit) {
    if (keys.isEmpty()) return
    val count = maxOf(frames, keys.maxOf { it.first } + 1, 2)
    val values = (0 until count).map(sample) + keys.map { it.second }
    val low = values.min(); val high = values.max()
    val span = (high - low).takeIf { it > 1e-4f } ?: 1f
    val bottom = low - span * .1f; val top = high + span * .1f
    var dragged by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    // The key whose Bezier handles show (tap a key), and a handle being dragged (0 out, 1 in).
    var selected by remember { mutableStateOf<Int?>(null) }
    var handle by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    val latestCurves by rememberUpdatedState(curves)
    val curve by rememberUpdatedState(onCurve)
    val latest by rememberUpdatedState(keys)
    val move by rememberUpdatedState(onMove)
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(120.dp).border(1.dp, colors.outline, RoundedCornerShape(8.dp))
        .semantics { contentDescription = label }
        .pointerInput(count, bottom, top) {
            detectTapGestures { at ->
                fun x(frame: Int) = size.width * frame / (count - 1f)
                fun y(value: Float) = size.height * (1f - (value - bottom) / (top - bottom))
                selected = latest.minByOrNull { (f, v) -> (Offset(x(f), y(v)) - at).getDistance() }
                    ?.takeIf { (f, v) -> (Offset(x(f), y(v)) - at).getDistance() < 24.dp.toPx() }?.first
            }
        }
        .pointerInput(count, bottom, top, selected) {
            fun x(frame: Int) = size.width * frame / (count - 1f)
            fun y(value: Float) = size.height * (1f - (value - bottom) / (top - bottom))
            fun handles(): List<Offset>? {
                val key = selected ?: return null
                return KeyframeGraphCurves.handles(latest, latestCurves, key)?.map { (f, v) -> Offset(size.width * f / (count - 1f), y(v)) }
            }
            detectDragGestures(
                onDragStart = { at ->
                    handles()?.withIndex()?.firstOrNull { (it.value - at).getDistance() < 20.dp.toPx() }?.let { handle = it.index to it.value; return@detectDragGestures }
                    val hit = latest.minByOrNull { (f, v) -> (Offset(x(f), y(v)) - at).getDistance() }
                    dragged = hit?.takeIf { (f, v) -> (Offset(x(f), y(v)) - at).getDistance() < 24.dp.toPx() }?.let { it.first to Offset(x(it.first), y(it.second)) }
                },
                onDrag = { change, amount ->
                    handle?.let { (i, p) -> handle = i to (p + amount); change.consume() }
                    dragged?.let { (f, p) -> dragged = f to (p + amount); change.consume() }
                },
                onDragEnd = {
                    handle?.let { (i, p) ->
                        val key = selected
                        val frameAt = (p.x / size.width * (count - 1))
                        val value = bottom + (1f - p.y / size.height) * (top - bottom)
                        if (key != null) KeyframeGraphCurves.moved(latest, latestCurves, key, i, frameAt, value)?.let { curve(key, it) }
                    }
                    handle = null
                    dragged?.let { (from, p) ->
                        val to = (p.x / size.width * (count - 1)).roundToInt().coerceAtLeast(0)
                        val value = bottom + (1f - p.y / size.height) * (top - bottom)
                        move(from, to, value)
                    }
                    dragged = null
                },
                onDragCancel = { dragged = null })
        }) {
        fun x(frame: Float) = size.width * frame / (count - 1f)
        fun y(value: Float) = size.height * (1f - (value - bottom) / (top - bottom))
        val curve = Path()
        for (f in 0 until count) { val p = Offset(x(f.toFloat()), y(sample(f))); if (f == 0) curve.moveTo(p.x, p.y) else curve.lineTo(p.x, p.y) }
        drawPath(curve, colors.primary, style = Stroke(1.5.dp.toPx()))
        // The selected key's Bezier handles towards the next key.
        selected?.let { key -> KeyframeGraphCurves.handles(keys, curves, key) }?.let { points ->
            val from = keys.first { it.first == selected }; val to = keys.sortedBy { it.first }.first { it.first > from.first }
            val ends = listOf(Offset(x(from.first.toFloat()), y(from.second)), Offset(x(to.first.toFloat()), y(to.second)))
            points.forEachIndexed { i, (f, v) ->
                val p = handle?.takeIf { it.first == i }?.second ?: Offset(x(f), y(v))
                drawLine(colors.outline, ends[i], p, 1.dp.toPx()); drawCircle(colors.primary, 4.dp.toPx(), p)
            }
        }
        keys.forEach { (f, v) ->
            val shown = dragged?.takeIf { it.first == f }?.second ?: Offset(x(f.toFloat()), y(v))
            drawCircle(colors.surface, 5.dp.toPx(), shown); drawCircle(colors.onSurface, 5.dp.toPx(), shown, style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** The graph editor's Bezier handles: where they sit for a key's segment, and the curve a dragged handle gives. */
internal object KeyframeGraphCurves {
    /** The curve a key's interpolation stands for when it has no handles of its own. */
    fun default(ease: app.inkloom.document.KeyEase): List<Float>? = when (ease) {
        app.inkloom.document.KeyEase.LINEAR -> listOf(1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f)
        app.inkloom.document.KeyEase.EASE -> listOf(.42f, 0f, .58f, 1f)
        app.inkloom.document.KeyEase.HOLD -> null
    }

    /** The two handles of [key]'s segment to the next key as (frame, value), or null for the last key or a held one. */
    fun handles(keys: List<Pair<Int, Float>>, curves: Map<Int, List<Float>?>, key: Int): List<Pair<Float, Float>>? {
        val sorted = keys.sortedBy { it.first }
        val index = sorted.indexOfFirst { it.first == key }
        val from = sorted.getOrNull(index) ?: return null
        val to = sorted.getOrNull(index + 1) ?: return null
        val c = curves[key] ?: return null
        val df = (to.first - from.first).toFloat(); val dv = to.second - from.second
        return listOf(from.first + c[0] * df to from.second + c[1] * dv, from.first + c[2] * df to from.second + c[3] * dv)
    }

    /** The curve after handle [which] (0 out, 1 in) of [key] moved to ([frame], [value]); x stays within the segment. */
    fun moved(keys: List<Pair<Int, Float>>, curves: Map<Int, List<Float>?>, key: Int, which: Int, frame: Float, value: Float): List<Float>? {
        val sorted = keys.sortedBy { it.first }
        val index = sorted.indexOfFirst { it.first == key }
        val from = sorted.getOrNull(index) ?: return null
        val to = sorted.getOrNull(index + 1) ?: return null
        val c = (curves[key] ?: return null).toMutableList()
        val df = (to.first - from.first).toFloat()
        val dv = (to.second - from.second).takeIf { kotlin.math.abs(it) > 1e-6f } ?: 1f
        c[which * 2] = ((frame - from.first) / df).coerceIn(0f, 1f)
        c[which * 2 + 1] = (value - from.second) / dv
        return c
    }
}

/** CSP's Go to specified frame: the frame number to select. */
@androidx.compose.runtime.Composable
internal fun GoToFrameDialog(frames: Int, tr: (String, String) -> String, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var number by remember { mutableStateOf(1) }
    StudioDialog(onDismissRequest = onDismiss, title = { androidx.compose.material3.Text(tr("Go to specified frame", "转到指定帧")) }, text = {
        StudioSliderRow(tr("Frame number", "帧编号"), number.toFloat(), 1f..frames.coerceAtLeast(1).toFloat(), { number = it.toInt() }, decimals = 0)
    }, confirmButton = { androidx.compose.material3.TextButton({ onGo(number - 1); onDismiss() }) { androidx.compose.material3.Text(tr("OK", "确定")) } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { androidx.compose.material3.Text(tr("Cancel", "取消")) } })
}
