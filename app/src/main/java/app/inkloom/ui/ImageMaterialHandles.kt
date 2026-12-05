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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.inkloom.document.ImageTiling
import app.inkloom.document.LayerGenerator
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** What one of an image material layer's handles changes. */
internal enum class ImageMaterialHandle { MOVE, SCALE, ROTATE }

/**
 * [material] after dragging [handle] from [from] to [to], page pixels on a [pageWidth] × [pageHeight]
 * page: the middle moves the picture, or slides the pattern when it tiles; the corner scales it about
 * its centre; the knob above turns it.
 */
internal fun ImageMaterialHandles.dragged(material: LayerGenerator.ImageMaterial, handle: ImageMaterialHandle, from: Offset, to: Offset,
    pageWidth: Float, pageHeight: Float): LayerGenerator.ImageMaterial {
    val centre = Offset(material.centerX * pageWidth, material.centerY * pageHeight)
    return when (handle) {
        ImageMaterialHandle.MOVE -> {
            val delta = to - from
            if (material.tiling == ImageTiling.NONE) material.copy(centerX = material.centerX + delta.x / pageWidth, centerY = material.centerY + delta.y / pageHeight)
            else {
                // The pattern slides under its frame: the drag in the picture's own axes, in copies.
                val radians = Math.toRadians(-material.angleDegrees.toDouble())
                val ix = (delta.x * cos(radians) - delta.y * sin(radians)).toFloat()
                val iy = (delta.x * sin(radians) + delta.y * cos(radians)).toFloat()
                val tileWidth = material.imageWidth * material.scale; val tileHeight = material.imageHeight * material.scale
                material.copy(offsetX = wrap(material.offsetX + ix / tileWidth), offsetY = wrap(material.offsetY + iy / tileHeight))
            }
        }
        ImageMaterialHandle.SCALE -> {
            val before = hypot(from.x - centre.x, from.y - centre.y).coerceAtLeast(1f)
            val after = hypot(to.x - centre.x, to.y - centre.y)
            material.copy(scale = (material.scale * after / before).coerceIn(LayerGenerator.ImageMaterial.MIN_SCALE, LayerGenerator.ImageMaterial.MAX_SCALE))
        }
        ImageMaterialHandle.ROTATE -> {
            val turn = Math.toDegrees((atan2(to.y - centre.y, to.x - centre.x) - atan2(from.y - centre.y, from.x - centre.x)).toDouble()).toFloat()
            material.copy(angleDegrees = ((material.angleDegrees + turn + 540f) % 360f) - 180f)
        }
    }
}

/** Offsets stay within one copy either way, as the controls allow. */
private fun wrap(value: Float): Float = ((value + 1f) % 2f + 2f) % 2f - 1f

internal object ImageMaterialHandles {
    /**
     * Where page pixel [p] shows in the page box, 0..1 of it. The material keeps whole-page
     * positions; the page box shows the visible (cropped) page.
     */
    fun shown(p: Offset, pageWidth: Float, pageHeight: Float, crop: app.inkloom.document.PageCrop): Offset =
        Offset(app.inkloom.document.FrameCrop.projectX(p.x / pageWidth, crop), app.inkloom.document.FrameCrop.projectY(p.y / pageHeight, crop))

    /** The page pixel shown at [fraction] (0..1) of the page box. */
    fun onPage(fraction: Offset, pageWidth: Float, pageHeight: Float, crop: app.inkloom.document.PageCrop): Offset =
        Offset(app.inkloom.document.FrameCrop.unprojectX(fraction.x, crop) * pageWidth, app.inkloom.document.FrameCrop.unprojectY(fraction.y, crop) * pageHeight)

    /** The picture's corners (one copy when it tiles), page pixels, clockwise from the top left. */
    fun corners(material: LayerGenerator.ImageMaterial, pageWidth: Float, pageHeight: Float): List<Offset> {
        val cx = material.centerX * pageWidth; val cy = material.centerY * pageHeight
        val hw = material.imageWidth * material.scale / 2f; val hh = material.imageHeight * material.scale / 2f
        val radians = Math.toRadians(material.angleDegrees.toDouble())
        val c = cos(radians).toFloat(); val s = sin(radians).toFloat()
        return listOf(-hw to -hh, hw to -hh, hw to hh, -hw to hh).map { (x, y) -> Offset(cx + x * c - y * s, cy + x * s + y * c) }
    }
}

/**
 * CSP's Object tool on an image material layer: its outline on the page, with a handle in the middle
 * to move it (or slide the pattern), one on a corner to scale it and one above it to turn it. Only
 * the handles take touches, so drawing and navigation still reach the canvas. A finished drag is
 * applied with [onCommit].
 */
@Composable
internal fun ImageMaterialHandleLayer(material: LayerGenerator.ImageMaterial, pageWidth: Float, pageHeight: Float,
    onCommit: (LayerGenerator.ImageMaterial) -> Unit, modifier: Modifier = Modifier, crop: app.inkloom.document.PageCrop = app.inkloom.document.PageCrop()) {
    var overlay by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var draft by remember(material) { mutableStateOf(material) }
    val commit by rememberUpdatedState(onCommit)
    val page = ViewSnapState.page
    val knob = with(LocalDensity.current) { KNOB_DP.dp.toPx() }
    fun toOverlay(p: Offset): Offset? {
        val own = overlay ?: return null; val box = page ?: return null
        if (!own.isAttached || !box.isAttached) return null
        val shown = ImageMaterialHandles.shown(p, pageWidth, pageHeight, crop)
        return own.localPositionOf(box, Offset(shown.x * box.size.width, shown.y * box.size.height))
    }
    fun toPage(p: Offset): Offset? {
        val own = overlay ?: return null; val box = page ?: return null
        if (!own.isAttached || !box.isAttached) return null
        val local = box.localPositionOf(own, p)
        return ImageMaterialHandles.onPage(Offset(local.x / box.size.width.coerceAtLeast(1), local.y / box.size.height.coerceAtLeast(1)), pageWidth, pageHeight, crop)
    }
    val corners = ImageMaterialHandles.corners(draft, pageWidth, pageHeight).map(::toOverlay)
    Box(modifier.fillMaxSize().onGloballyPositioned { overlay = it }) {
        if (corners.any { it == null }) return@Box
        val shown = corners.filterNotNull()
        val centre = Offset(shown.sumOf { it.x.toDouble() }.toFloat() / 4f, shown.sumOf { it.y.toDouble() }.toFloat() / 4f)
        val topMiddle = (shown[0] + shown[1]) / 2f
        val up = (topMiddle - centre).let { d -> val l = d.getDistance().coerceAtLeast(1f); d / l }
        val rotateAt = topMiddle + up * knob * 1.6f
        Canvas(Modifier.fillMaxSize()) {
            val outline = Path().apply { moveTo(shown[0].x, shown[0].y); shown.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            drawPath(outline, HANDLE_COLOR, style = Stroke(1.5.dp.toPx()))
            drawLine(HANDLE_COLOR, topMiddle, rotateAt, 1.dp.toPx())
        }
        listOf(ImageMaterialHandle.MOVE to centre, ImageMaterialHandle.SCALE to shown[2], ImageMaterialHandle.ROTATE to rotateAt).forEach { (handle, at) ->
            HandleKnob(handle, at, knob, toPage = ::toPage,
                onDrag = { from, to -> draft = ImageMaterialHandles.dragged(material, handle, from, to, pageWidth, pageHeight) },
                onEnd = { if (draft != material) commit(draft) })
        }
    }
}

@Composable
private fun HandleKnob(handle: ImageMaterialHandle, at: Offset, size: Float, toPage: (Offset) -> Offset?,
    onDrag: (Offset, Offset) -> Unit, onEnd: () -> Unit) {
    val label = when (handle) {
        ImageMaterialHandle.MOVE -> tr("Move", "移动")
        ImageMaterialHandle.SCALE -> tr("Scale", "缩放")
        ImageMaterialHandle.ROTATE -> tr("Rotate", "旋转")
    }
    val position by rememberUpdatedState(at)
    // The drag runs in one coroutine per handle: it must reach the latest layer and draft, not the first ones.
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    val shape = RoundedCornerShape(3.dp)
    Box(Modifier.offset { IntOffset((at.x - size / 2f).roundToInt(), (at.y - size / 2f).roundToInt()) }
        .size(with(LocalDensity.current) { size.toDp() })
        .background(Color.White, shape).border(1.5.dp, HANDLE_COLOR, shape)
        .semantics { contentDescription = label }
        .pointerInput(handle) {
            var start = Offset.Zero; var current = Offset.Zero
            detectDragGestures(
                onDragStart = { local -> start = position + local - Offset(size / 2f, size / 2f); current = start },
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
