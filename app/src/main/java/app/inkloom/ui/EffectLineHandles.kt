package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.inkloom.document.EffectLineKind
import app.inkloom.document.EffectLineReference
import app.inkloom.document.EffectLineShape
import app.inkloom.document.EffectLineShapes
import app.inkloom.document.LayerGenerator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** One handle of a lines layer: the whole reference, the ellipse's size, one reference point, or Make curve's control point. */
internal sealed interface EffectLineHandle {
    data object Move : EffectLineHandle
    data object Size : EffectLineHandle
    data class Point(val index: Int) : EffectLineHandle
    data object Bend : EffectLineHandle
}

/** Where a lines layer's handles sit and what dragging them does, in page pixels on a [width] × [height] page. */
internal object EffectLineHandles {
    fun handles(g: LayerGenerator.EffectLines, width: Float, height: Float): List<Pair<EffectLineHandle, Offset>> {
        val shape = g.csp
        val points = shape?.points?.chunked(2)?.map { (x, y) -> Offset(x * width, y * height) }
        val out = mutableListOf<Pair<EffectLineHandle, Offset>>()
        if (points != null && points.isNotEmpty()) {
            out += EffectLineHandle.Move to Offset(points.sumOf { it.x.toDouble() }.toFloat() / points.size, points.sumOf { it.y.toDouble() }.toFloat() / points.size)
            points.forEachIndexed { i, p -> out += EffectLineHandle.Point(i) to p }
        } else if (g.kind != EffectLineKind.SPEED) {
            val cx = g.centerX * width; val cy = g.centerY * height
            out += EffectLineHandle.Move to Offset(cx, cy)
            out += EffectLineHandle.Size to Offset(cx + g.innerWidth * width / 2f, cy + g.innerHeight * height / 2f)
        }
        if (shape?.makeCurve == true) sample(g, shape, width, height)?.let { (anchor, normal, length) -> out += EffectLineHandle.Bend to anchor + normal * (shape.bend * length) }
        return out
    }

    /** A line Make curve's control point stands for: its middle, its normal and its length. */
    private fun sample(g: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float): Triple<Offset, Offset, Float>? {
        val length = shape.length
        if (g.kind == EffectLineKind.SPEED) {
            val reference = EffectLineShapes.referenceLine(g, shape, width, height)
            val (a, b) = reference.first() to reference.last()
            val p = Offset((a.first + b.first) / 2f, (a.second + b.second) / 2f)
            val r = Math.toRadians(g.angleDegrees.toDouble()); val u = Offset(cos(r).toFloat(), sin(r).toFloat())
            val mid = p + u * when (g.reference) { EffectLineReference.INNER -> length / 2f; EffectLineReference.MIDDLE -> 0f; EffectLineReference.OUTER -> -length / 2f }
            return Triple(mid, Offset(-u.y, u.x), length)
        }
        val (cx, cy) = EffectLineShapes.centre(g, shape, width, height)
        val start = EffectLineShapes.rayHit(EffectLineShapes.outline(g, shape, width, height), cx, cy, 0f) ?: return null
        val d = start.first - cx
        val mid = Offset(cx + d + when (g.reference) { EffectLineReference.INNER -> length / 2f; EffectLineReference.MIDDLE -> 0f; EffectLineReference.OUTER -> -length / 2f }, cy)
        return Triple(mid, Offset(0f, 1f), length)
    }

    /** [g] after dragging [handle] from [from] to [to], page pixels. */
    fun dragged(g: LayerGenerator.EffectLines, handle: EffectLineHandle, from: Offset, to: Offset, width: Float, height: Float): LayerGenerator.EffectLines {
        val shape = g.csp
        val dx = (to.x - from.x) / width; val dy = (to.y - from.y) / height
        return when (handle) {
            EffectLineHandle.Move -> g.copy(centerX = g.centerX + dx, centerY = g.centerY + dy,
                csp = shape?.copy(points = shape.points?.mapIndexed { i, v -> if (i % 2 == 0) v + dx else v + dy }))
            EffectLineHandle.Size -> g.copy(innerWidth = abs(to.x / width - g.centerX) * 2f, innerHeight = abs(to.y / height - g.centerY) * 2f)
            is EffectLineHandle.Point -> g.copy(csp = shape?.copy(points = shape.points?.mapIndexed { i, v ->
                when (i) { handle.index * 2 -> to.x / width; handle.index * 2 + 1 -> to.y / height; else -> v }
            }))
            EffectLineHandle.Bend -> {
                val s = shape ?: return g
                val (anchor, normal, length) = sample(g, s.copy(bend = 0f), width, height) ?: return g
                val off = (to - anchor).let { it.x * normal.x + it.y * normal.y }
                g.copy(csp = s.copy(bend = (off / length.coerceAtLeast(1f)).coerceIn(-.5f, .5f)))
            }
        }
    }

    /** The reference line or figure as drawn on the canvas, page pixels. */
    fun reference(g: LayerGenerator.EffectLines, width: Float, height: Float): Pair<List<Offset>, Boolean> {
        val shape = g.csp ?: EffectLineShape()
        return if (g.kind == EffectLineKind.SPEED) EffectLineShapes.referenceLine(g, shape, width, height).map { Offset(it.first, it.second) } to false
        else EffectLineShapes.outline(g, shape, width, height).map { Offset(it.first, it.second) } to true
    }
}

/**
 * CSP's Object tool on a focus, speed or flash lines layer: its reference line or figure on the page,
 * with handles to move it, size the ellipse, move each reference point and, with Make curve, drag the
 * lines' control point. A finished drag is applied with [onCommit].
 */
@Composable
internal fun EffectLineHandleLayer(lines: LayerGenerator.EffectLines, pageWidth: Float, pageHeight: Float,
    onCommit: (LayerGenerator.EffectLines) -> Unit, modifier: Modifier = Modifier) {
    var overlay by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var draft by remember(lines) { mutableStateOf(lines) }
    val commit by rememberUpdatedState(onCommit)
    val page = ViewSnapState.page
    val knob = with(LocalDensity.current) { KNOB_DP.dp.toPx() }
    fun toOverlay(p: Offset): Offset? {
        val own = overlay ?: return null; val box = page ?: return null
        if (!own.isAttached || !box.isAttached) return null
        return own.localPositionOf(box, Offset(p.x / pageWidth * box.size.width, p.y / pageHeight * box.size.height))
    }
    fun toPage(p: Offset): Offset? {
        val own = overlay ?: return null; val box = page ?: return null
        if (!own.isAttached || !box.isAttached) return null
        val local = box.localPositionOf(own, p)
        return Offset(local.x / box.size.width.coerceAtLeast(1) * pageWidth, local.y / box.size.height.coerceAtLeast(1) * pageHeight)
    }
    val (outline, closed) = EffectLineHandles.reference(draft, pageWidth, pageHeight)
    val shownOutline = outline.mapNotNull(::toOverlay)
    Box(modifier.fillMaxSize().onGloballyPositioned { overlay = it }) {
        if (shownOutline.size < 2) return@Box
        Canvas(Modifier.fillMaxSize()) {
            val path = Path().apply { moveTo(shownOutline[0].x, shownOutline[0].y); shownOutline.drop(1).forEach { lineTo(it.x, it.y) }; if (closed) close() }
            drawPath(path, HANDLE_COLOR, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))))
        }
        EffectLineHandles.handles(draft, pageWidth, pageHeight).forEach { (handle, at) ->
            val shown = toOverlay(at) ?: return@forEach
            EffectLineKnob(handle, shown, knob, toPage = ::toPage,
                onDrag = { from, to -> draft = EffectLineHandles.dragged(lines, handle, from, to, pageWidth, pageHeight) },
                onEnd = { if (draft != lines) commit(draft) })
        }
    }
}

@Composable
private fun EffectLineKnob(handle: EffectLineHandle, at: Offset, size: Float, toPage: (Offset) -> Offset?,
    onDrag: (Offset, Offset) -> Unit, onEnd: () -> Unit) {
    val label = when (handle) {
        EffectLineHandle.Move -> tr("Move", "移动")
        EffectLineHandle.Size -> tr("Scale", "缩放")
        is EffectLineHandle.Point -> tr("Control point", "控制点")
        EffectLineHandle.Bend -> tr("Make curve", "曲线化")
    }
    val position by rememberUpdatedState(at)
    val shape = if (handle is EffectLineHandle.Point || handle == EffectLineHandle.Bend) RoundedCornerShape(50) else RoundedCornerShape(3.dp)
    val side = if (handle is EffectLineHandle.Point) size * .7f else size
    Box(Modifier.offset { IntOffset((at.x - side / 2f).roundToInt(), (at.y - side / 2f).roundToInt()) }
        .size(with(LocalDensity.current) { side.toDp() })
        .background(Color.White, shape).border(1.5.dp, HANDLE_COLOR, shape)
        .semantics { contentDescription = label }
        .pointerInput(handle) {
            var start = Offset.Zero; var current = Offset.Zero
            detectDragGestures(
                onDragStart = { local -> start = position + local - Offset(side / 2f, side / 2f); current = start },
                onDrag = { change, amount ->
                    change.consume(); current += amount
                    val from = toPage(start); val to = toPage(current)
                    if (from != null && to != null) onDrag(from, to)
                },
                onDragEnd = onEnd,
                onDragCancel = onEnd,
            )
        })
}

private const val KNOB_DP = 22
private val HANDLE_COLOR = Color(0xFF2F80ED)

/** The Object tool's handles for the layer's generator: image material or focus, speed and flash lines. */
@Composable
internal fun GeneratedLayerHandles(generator: LayerGenerator?, pageWidth: Float, pageHeight: Float, onCommit: (LayerGenerator) -> Unit, modifier: Modifier = Modifier) {
    when (generator) {
        is LayerGenerator.ImageMaterial -> ImageMaterialHandleLayer(generator, pageWidth, pageHeight, onCommit, modifier)
        is LayerGenerator.EffectLines -> EffectLineHandleLayer(generator, pageWidth, pageHeight, onCommit, modifier)
        else -> Unit
    }
}
