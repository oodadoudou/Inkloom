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
                           curves: Map<Int, List<Float>?> = emptyMap(), onCurves: (Map<Int, List<Float>>) -> Unit = {},
                           /** Keys whose curve is split before and after them; the others keep their two handles in line. */
                           split: Set<Int> = emptySet(),
                           /** CSP's Snap to X axis (handles to whole frames) and Snap to Y axis (values to the grid lines). */
                           snapX: Boolean = false, snapY: Boolean = false,
                           onMove: (from: Int, to: Int, value: Float) -> Unit) {
    if (keys.isEmpty()) return
    val count = maxOf(frames, keys.maxOf { it.first } + 1, 2)
    val values = (0 until count).map(sample) + keys.map { it.second }
    val low = values.min(); val high = values.max()
    val span = (high - low).takeIf { it > 1e-4f } ?: 1f
    val bottom = low - span * .1f; val top = high + span * .1f
    val step = KeyframeGraphCurves.gridStep(top - bottom)
    fun snapped(value: Float) = if (snapY) KeyframeGraphCurves.snap(value, step) else value
    var dragged by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    // The key whose Bezier handles show (tap a key), and a handle being dragged (0 out, 1 in).
    var selected by remember { mutableStateOf<Int?>(null) }
    var handle by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    val latestCurves by rememberUpdatedState(curves)
    val curve by rememberUpdatedState(onCurves)
    val latestSplit by rememberUpdatedState(split)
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
                        val frameAt = (p.x / size.width * (count - 1)).let { if (snapX) kotlin.math.round(it) else it }
                        val value = snapped(bottom + (1f - p.y / size.height) * (top - bottom))
                        if (key != null) KeyframeGraphCurves.moved(latest, latestCurves, key, i, frameAt, value)?.let { moved ->
                            curve(mapOf(key to moved) + KeyframeGraphCurves.linked(latest.map { it.first }, latestCurves + (key to moved), key, i, latestSplit))
                        }
                    }
                    handle = null
                    dragged?.let { (from, p) ->
                        val to = KeyframeGraphCurves.between(latest.map { it.first }, from, (p.x / size.width * (count - 1)).roundToInt())
                        val value = snapped(bottom + (1f - p.y / size.height) * (top - bottom))
                        move(from, to, value)
                    }
                    dragged = null
                },
                onDragCancel = { dragged = null })
        }) {
        fun x(frame: Float) = size.width * frame / (count - 1f)
        fun y(value: Float) = size.height * (1f - (value - bottom) / (top - bottom))
        if (snapY) generateSequence(kotlin.math.ceil(bottom / step) * step) { it + step }.takeWhile { it <= top }.forEach { v ->
            drawLine(colors.outline.copy(alpha = .35f), Offset(0f, y(v)), Offset(size.width, y(v)), 1f)
        }
        if (snapX && count <= 120) for (f in 1 until count - 1) drawLine(colors.outline.copy(alpha = .18f), Offset(x(f.toFloat()), 0f), Offset(x(f.toFloat()), size.height), 1f)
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
    /**
     * The frame a key dragged from [from] towards [to] lands on: between its neighbours, as in CSP's
     * graph editor, so it never lands on another key and replaces it.
     */
    fun between(frames: List<Int>, from: Int, to: Int): Int {
        val before = frames.filter { it < from }.maxOrNull()?.plus(1) ?: 0
        val after = frames.filter { it > from }.minOrNull()?.minus(1) ?: Int.MAX_VALUE
        return to.coerceIn(before, maxOf(before, after))
    }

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

    /** Grid lines about every eighth of [span], at 1, 2 or 5 times a power of ten. */
    fun gridStep(span: Float): Float {
        val raw = (span / 8f).coerceAtLeast(1e-4f)
        val power = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(raw.toDouble()))).toFloat()
        return listOf(1f, 2f, 5f, 10f).map { it * power }.first { it >= raw }
    }

    fun snap(value: Float, step: Float): Float = kotlin.math.round(value / step) * step

    /**
     * The other curves a moved handle carries along: unless the key it turns about is in [split], the
     * handle on the key's other side turns to stay in line with it, keeping its reach. [which] 0 is the
     * outgoing handle of [key] (the key's incoming one follows), 1 the incoming handle of the key after
     * [key] (that key's outgoing one follows). Curves are shared by every value of a key, so "in line"
     * means the same rate of progress per frame on both sides.
     */
    fun linked(frames: List<Int>, curves: Map<Int, List<Float>?>, key: Int, which: Int, split: Set<Int>): Map<Int, List<Float>> {
        val sorted = frames.distinct().sorted()
        val index = sorted.indexOf(key)
        if (index < 0) return emptyMap()
        val c = curves[key] ?: return emptyMap()
        val length = (sorted.getOrNull(index + 1) ?: return emptyMap()) - key
        return if (which == 0) {
            val before = sorted.getOrNull(index - 1) ?: return emptyMap()
            if (key in split || c[0] < 1e-4f) return emptyMap()
            val incoming = curves[before] ?: return emptyMap()
            val slope = c[1] / c[0] * (key - before) / length
            val reach = 1f - incoming[2]
            mapOf(before to listOf(incoming[0], incoming[1], 1f - reach, 1f - slope * reach))
        } else {
            val pivot = sorted[index + 1]
            val after = sorted.getOrNull(index + 2) ?: return emptyMap()
            if (pivot in split || 1f - c[2] < 1e-4f) return emptyMap()
            val outgoing = curves[pivot] ?: return emptyMap()
            val slope = (1f - c[3]) / (1f - c[2]) * (after - pivot) / length
            val reach = outgoing[0]
            mapOf(pivot to listOf(reach, slope * reach, outgoing[2], outgoing[3]))
        }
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
