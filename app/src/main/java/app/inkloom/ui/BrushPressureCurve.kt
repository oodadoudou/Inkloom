package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushDynamicsChannels
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.EditorCurves
import app.inkloom.brushpresetv5.PressureCurveEditing
import app.inkloom.document.BrushCurvePoint
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper

private val GraphShape = RoundedCornerShape(8.dp)

/** The Brush Studio's curve for one `*CurveShape` option, drawn with the production evaluator. */
@Composable
internal fun BrushPressureCurve(
    id: String,
    preset: BrushPresetV5,
    language: UiLanguage,
    onValue: (BrushPresetV5) -> Unit,
    onFinished: () -> Unit = {},
) {
    val channel = requireNotNull(BrushDynamicsChannels.all.firstOrNull { it.curveShapeId == id }) { "Unknown pressure channel: $id" }
    val latest by rememberUpdatedState(preset)
    PressureCurveEditor(
        points = BrushDynamicsChannels.curveOf(preset.dynamics.pressure, channel.target),
        onPoints = { onValue(BrushDynamicsChannels.withCurve(latest, channel, it)) },
        description = language.text("Editable brush pressure curve", "可编辑的笔刷压力曲线"),
        modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth().aspectRatio(1f),
        inset = 16.dp,
        onFinished = onFinished,
    )
}

/**
 * A pressure graph edited by hand: drag a point, tap empty space to add one, drag an inner point off
 * the graph to remove it. [points] and [onPoints] use the stored form (empty is linear), and the
 * curve is drawn with the evaluator strokes use, including non-monotonic imported curves.
 */
@Composable
internal fun PressureCurveEditor(
    points: List<BrushCurvePoint>,
    onPoints: (List<BrushCurvePoint>) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    graphSize: Dp? = null,
    inset: Dp = 10.dp,
    onFinished: () -> Unit = {},
) {
    val current by rememberUpdatedState(points)
    val update by rememberUpdatedState(onPoints)
    val finish by rememberUpdatedState(onFinished)
    val sized = graphSize?.let { modifier.size(it) } ?: modifier
    Canvas(sized.clip(GraphShape).background(Paper).border(1.dp, OutlineSoft, GraphShape)
        .semantics { contentDescription = description }
        .pointerInput(Unit) {
            val pad = inset.toPx()
            fun graphX(x: Float) = (x - pad) / (size.width - 2 * pad).coerceAtLeast(1f)
            fun graphY(y: Float) = 1f - (y - pad) / (size.height - 2 * pad).coerceAtLeast(1f)
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val radius = 24.dp.toPx() / (size.width - 2 * pad).coerceAtLeast(1f)
                val drag = PressureCurveEditing.startDrag(current, graphX(down.position.x), graphY(down.position.y), radius)
                    ?: return@awaitEachGesture
                down.consume()
                update(drag.at(graphX(down.position.x), graphY(down.position.y)))
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    update(drag.at(graphX(change.position.x), graphY(change.position.y)))
                    if (!change.pressed) break
                }
                finish()
            }
        }) {
        drawCurveGraph(PressureCurveEditing.editable(points), inset.toPx())
    }
}

private fun DrawScope.drawCurveGraph(points: List<BrushCurvePoint>, pad: Float) {
    val width = size.width - 2 * pad
    val height = size.height - 2 * pad
    fun at(x: Float, y: Float) = Offset(pad + x * width, pad + (1f - y) * height)
    for (i in 0..4) {
        drawLine(OutlineSoft, at(i / 4f, 0f), at(i / 4f, 1f))
        drawLine(OutlineSoft, at(0f, i / 4f), at(1f, i / 4f))
    }
    val path = Path()
    for (i in 0..256) {
        val input = i / 256f
        val point = at(input, EditorCurves.evaluate(points, input))
        if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    drawPath(path, Ink, style = Stroke(2.dp.toPx()))
    points.forEach { point ->
        val center = at(point.x, point.y)
        drawCircle(Paper, 7.dp.toPx(), center)
        drawCircle(Ink, 4.5.dp.toPx(), center)
    }
}
