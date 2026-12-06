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
import app.inkloom.document.EffectLineAxis
import app.inkloom.document.EffectLineKind
import app.inkloom.document.PlacedBend
import app.inkloom.document.EffectLineShape
import app.inkloom.document.EffectLineShapes
import app.inkloom.document.LayerGenerator
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One handle of a lines layer: the whole reference, the ellipse's size, one reference point, or one line's Make curve control point. */
internal sealed interface EffectLineHandle {
    data object Move : EffectLineHandle
    data object Size : EffectLineHandle
    data class Point(val index: Int) : EffectLineHandle
    data class Bend(val line: Int) : EffectLineHandle
}

/** Where a lines layer's handles sit and what dragging them does, in page pixels on a [width] × [height] page. */
internal object EffectLineHandles {
    fun handles(g: LayerGenerator.EffectLines, width: Float, height: Float): List<Pair<EffectLineHandle, Offset>> {
        val shape = g.shape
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
        if (shape?.makeCurve == true) {
            val axes = EffectLineShapes.axes(g, shape, width, height)
            val bends = EffectLineShapes.bends(axes, shape, g.kind != EffectLineKind.SPEED)
            axes.forEach { axis ->
                val (anchor, normal) = frame(axis) ?: return@forEach
                out += EffectLineHandle.Bend(axis.index) to anchor + normal * EffectLineShapes.bow(axis, shape, bends)
            }
        }
        return out
    }

    /** A line's middle and its left normal, as Make curve bows it; null for a line too short to bend. */
    private fun frame(axis: EffectLineAxis): Pair<Offset, Offset>? {
        val length = hypot(axis.x1 - axis.x0, axis.y1 - axis.y0)
        if (length < .5f) return null
        return Offset((axis.x0 + axis.x1) / 2f, (axis.y0 + axis.y1) / 2f) to Offset(-(axis.y1 - axis.y0) / length, (axis.x1 - axis.x0) / length)
    }

    /** [g] after dragging [handle] from [from] to [to], page pixels. */
    fun dragged(g: LayerGenerator.EffectLines, handle: EffectLineHandle, from: Offset, to: Offset, width: Float, height: Float): LayerGenerator.EffectLines {
        val shape = g.shape
        val dx = (to.x - from.x) / width; val dy = (to.y - from.y) / height
        return when (handle) {
            EffectLineHandle.Move -> g.copy(centerX = g.centerX + dx, centerY = g.centerY + dy,
                shape = shape?.copy(points = shape.points?.mapIndexed { i, v -> if (i % 2 == 0) v + dx else v + dy }))
            EffectLineHandle.Size -> g.copy(innerWidth = abs(to.x / width - g.centerX) * 2f, innerHeight = abs(to.y / height - g.centerY) * 2f)
            is EffectLineHandle.Point -> g.copy(shape = shape?.copy(points = shape.points?.mapIndexed { i, v ->
                when (i) { handle.index * 2 -> to.x / width; handle.index * 2 + 1 -> to.y / height; else -> v }
            }))
            is EffectLineHandle.Bend -> {
                val s = shape ?: return g
                val axes = EffectLineShapes.axes(g, s, width, height)
                val axis = axes.firstOrNull { it.index == handle.line } ?: return g
                val (anchor, normal) = frame(axis) ?: return g
                val off = (to - anchor).let { it.x * normal.x + it.y * normal.y }
                val length = hypot(axis.x1 - axis.x0, axis.y1 - axis.y0)
                // The control point is kept by where the line is, replacing any that belonged to this line.
                val around = g.kind != EffectLineKind.SPEED
                val others = s.placedBends.filter { EffectLineShapes.nearest(axes, it.place, around).index != handle.line }
                g.copy(shape = s.copy(bends = s.bends - handle.line, placedBends = others + PlacedBend(axis.place, (off / length).coerceIn(-.5f, .5f))))
            }
        }
    }

    /** The reference line or figure as drawn on the canvas, page pixels. */
    fun reference(g: LayerGenerator.EffectLines, width: Float, height: Float): Pair<List<Offset>, Boolean> {
        val shape = g.shape ?: EffectLineShape()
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
    onCommit: (LayerGenerator.EffectLines) -> Unit, modifier: Modifier = Modifier, crop: app.inkloom.document.PageCrop = app.inkloom.document.PageCrop()) {
    var overlay by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var draft by remember(lines) { mutableStateOf(lines) }
    val commit by rememberUpdatedState(onCommit)
    val page = ViewSnapState.page
    val knob = with(LocalDensity.current) { KNOB_DP.dp.toPx() }
    fun toOverlay(p: Offset): Offset? {
        val own = overlay ?: return null; val box = page ?: return null
        if (!own.isAttached || !box.isAttached) return null
        // The lines keep whole-page positions; the page box shows the visible (cropped) page.
        return own.localPositionOf(box, Offset(app.inkloom.document.FrameCrop.projectX(p.x / pageWidth, crop) * box.size.width,
            app.inkloom.document.FrameCrop.projectY(p.y / pageHeight, crop) * box.size.height))
    }
    fun toPage(p: Offset): Offset? {
        val own = overlay ?: return null; val box = page ?: return null
        if (!own.isAttached || !box.isAttached) return null
        val local = box.localPositionOf(own, p)
        return Offset(app.inkloom.document.FrameCrop.unprojectX(local.x / box.size.width.coerceAtLeast(1), crop) * pageWidth,
            app.inkloom.document.FrameCrop.unprojectY(local.y / box.size.height.coerceAtLeast(1), crop) * pageHeight)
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
        is EffectLineHandle.Bend -> tr("Make curve", "曲线化")
    }
    val position by rememberUpdatedState(at)
    // The drag runs in one coroutine per handle: it must reach the latest layer and draft, not the first ones.
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val shape = if (handle is EffectLineHandle.Point || handle is EffectLineHandle.Bend) RoundedCornerShape(50) else RoundedCornerShape(3.dp)
    val side = when (handle) { is EffectLineHandle.Point -> size * .7f; is EffectLineHandle.Bend -> size * .5f; else -> size }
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
                    if (from != null && to != null) drag(from, to)
                },
                onDragEnd = { end() },
                onDragCancel = { end() },
            )
        })
}

private const val KNOB_DP = 22
private val HANDLE_COLOR = Color(0xFF2F80ED)

/** The Object tool's handles for the layer's generator: image material or focus, speed and flash lines. */
@Composable
internal fun GeneratedLayerHandles(generator: LayerGenerator?, pageWidth: Float, pageHeight: Float, onCommit: (LayerGenerator) -> Unit, modifier: Modifier = Modifier,
                                   crop: app.inkloom.document.PageCrop = app.inkloom.document.PageCrop()) {
    when (generator) {
        is LayerGenerator.ImageMaterial -> ImageMaterialHandleLayer(generator, pageWidth, pageHeight, onCommit, modifier, crop)
        is LayerGenerator.EffectLines -> EffectLineHandleLayer(generator, pageWidth, pageHeight, onCommit, modifier, crop)
        else -> Unit
    }
}
