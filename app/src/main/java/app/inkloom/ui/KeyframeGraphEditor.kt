package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
                           onMove: (from: Int, to: Int, value: Float) -> Unit) {
    if (keys.isEmpty()) return
    val count = maxOf(frames, keys.maxOf { it.first } + 1, 2)
    val values = (0 until count).map(sample) + keys.map { it.second }
    val low = values.min(); val high = values.max()
    val span = (high - low).takeIf { it > 1e-4f } ?: 1f
    val bottom = low - span * .1f; val top = high + span * .1f
    var dragged by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    val latest by rememberUpdatedState(keys)
    val move by rememberUpdatedState(onMove)
    val colors = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(120.dp).border(1.dp, colors.outline, RoundedCornerShape(8.dp))
        .semantics { contentDescription = label }
        .pointerInput(count, bottom, top) {
            fun x(frame: Int) = size.width * frame / (count - 1f)
            fun y(value: Float) = size.height * (1f - (value - bottom) / (top - bottom))
            detectDragGestures(
                onDragStart = { at ->
                    val hit = latest.minByOrNull { (f, v) -> (Offset(x(f), y(v)) - at).getDistance() }
                    dragged = hit?.takeIf { (f, v) -> (Offset(x(f), y(v)) - at).getDistance() < 24.dp.toPx() }?.let { it.first to Offset(x(it.first), y(it.second)) }
                },
                onDrag = { change, amount -> dragged?.let { (f, p) -> dragged = f to (p + amount); change.consume() } },
                onDragEnd = {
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
        keys.forEach { (f, v) ->
            val shown = dragged?.takeIf { it.first == f }?.second ?: Offset(x(f.toFloat()), y(v))
            drawCircle(colors.surface, 5.dp.toPx(), shown); drawCircle(colors.onSurface, 5.dp.toPx(), shown, style = Stroke(1.5.dp.toPx()))
        }
    }
}
