package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * Where the page sits on screen, for the ruler bar: [coordinates] of the page box (with the view's
 * zoom, rotation and flips) and its size in page pixels; values count from [originX], [originY].
 */
internal class RulerBarPage(
    val coordinates: LayoutCoordinates,
    val pageWidth: Float,
    val pageHeight: Float,
    val originX: Float,
    val originY: Float,
)

/** One bar's scale: page pixel `t` along the page axis it shows sits at `start + perPixel * t` across the bar. */
internal data class RulerBarScale(val pageXAxis: Boolean, val start: Float, val perPixel: Float, val origin: Float) {
    /** Page pixels between labelled marks, so labels stand at least [minimumGapPx] apart. */
    fun step(minimumGapPx: Float): Float {
        val raw = minimumGapPx / abs(perPixel).coerceAtLeast(1e-6f)
        val magnitude = 10f.pow(floor(log10(raw)))
        return listOf(1f, 2f, 5f, 10f).first { it * magnitude >= raw } * magnitude
    }

    /** Page pixel values of the marks every [step] that fall between [from] and [to] across the bar. */
    fun marks(from: Float, to: Float, step: Float): List<Float> {
        val a = (from - start) / perPixel + 0f
        val b = (to - start) / perPixel
        val low = ceil((minOf(a, b) - origin) / step).toInt()
        val high = floor((maxOf(a, b) - origin) / step).toInt()
        return if (high - low > MAX_MARKS) emptyList() else (low..high).map { origin + it * step }
    }

    fun position(pagePixel: Float): Float = start + perPixel * pagePixel

    companion object {
        private const val MAX_MARKS = 2000

        /**
         * The scale for a bar running along screen x ([horizontal]) or y: it shows whichever page
         * axis runs most nearly along it, so a turned view still reads.
         */
        fun of(page: RulerBarPage, overlay: LayoutCoordinates, horizontal: Boolean): RulerBarScale? {
            if (!page.coordinates.isAttached || !overlay.isAttached || page.pageWidth <= 0f || page.pageHeight <= 0f) return null
            val size = page.coordinates.size
            val zero = overlay.localPositionOf(page.coordinates, Offset.Zero)
            val alongX = (overlay.localPositionOf(page.coordinates, Offset(size.width.toFloat(), 0f)) - zero) / page.pageWidth
            val alongY = (overlay.localPositionOf(page.coordinates, Offset(0f, size.height.toFloat())) - zero) / page.pageHeight
            fun across(o: Offset) = if (horizontal) o.x else o.y
            val pageXAxis = abs(across(alongX)) >= abs(across(alongY))
            val unit = across(if (pageXAxis) alongX else alongY)
            if (abs(unit) < 1e-6f) return null
            return RulerBarScale(pageXAxis, across(zero), unit, if (pageXAxis) page.originX else page.originY)
        }
    }
}

/**
 * CSP's View > Ruler bar: page-pixel scales along the top and the left of the canvas, counted from
 * the grid origin. Dragging out of the top bar makes a horizontal guide, out of the left one a
 * vertical guide ([onGuide] gets whether it is vertical and its place as a page fraction).
 */
@Composable
internal fun RulerBarOverlay(page: RulerBarPage?, onGuide: (Boolean, Float) -> Unit, modifier: Modifier = Modifier) {
    var overlay by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var drag by remember { mutableStateOf<Pair<Boolean, Offset>?>(null) }
    val density = LocalDensity.current
    val barPx = with(density) { BAR_DP.dp.toPx() }
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val line = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val guide = Color(GUIDE_COLOR)
    val labelPaint = remember(ink, density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = ink.toArgb(); textSize = with(density) { 9.sp.toPx() } }
    }
    fun scale(horizontal: Boolean) = page?.let { p -> overlay?.let { RulerBarScale.of(p, it, horizontal) } }
    fun finish(horizontalBar: Boolean, at: Offset) {
        val p = page ?: return
        val own = overlay ?: return
        val beyond = if (horizontalBar) at.y > barPx else at.x > barPx
        val bar = scale(horizontalBar) ?: return
        if (!beyond || !p.coordinates.isAttached) return
        val local = p.coordinates.localPositionOf(own, at)
        val size = p.coordinates.size
        // The guide runs along the bar, so it fixes the page axis the bar does not show.
        val vertical = !bar.pageXAxis
        onGuide(vertical, if (vertical) local.x / size.width else local.y / size.height)
    }
    Box(modifier.fillMaxSize().onGloballyPositioned { overlay = it }) {
        drag?.let { (horizontalBar, at) ->
            Canvas(Modifier.fillMaxSize()) {
                if (horizontalBar) drawLine(guide, Offset(0f, at.y), Offset(size.width, at.y), 1.5f)
                else drawLine(guide, Offset(at.x, 0f), Offset(at.x, size.height), 1.5f)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(BAR_DP.dp).barDrag(true, Offset.Zero, { drag = it }, ::finish)) {
            drawBar(scale(true), horizontal = true, surface, line, labelPaint)
        }
        Canvas(Modifier.padding(top = BAR_DP.dp).fillMaxHeight().width(BAR_DP.dp).barDrag(false, Offset(0f, barPx), { drag = it }, ::finish)) {
            drawBar(scale(false), horizontal = false, surface, line, labelPaint, offset = barPx)
        }
    }
}

private fun Modifier.barDrag(horizontalBar: Boolean, shift: Offset, onDrag: (Pair<Boolean, Offset>?) -> Unit, onEnd: (Boolean, Offset) -> Unit) =
    pointerInput(horizontalBar) {
        var at = Offset.Zero
        detectDragGestures(
            onDragStart = { at = it + shift; onDrag(horizontalBar to at) },
            onDrag = { change, amount -> change.consume(); at += amount; onDrag(horizontalBar to at) },
            onDragEnd = { onDrag(null); onEnd(horizontalBar, at) },
            onDragCancel = { onDrag(null) },
        )
    }

/** One bar: its ground, the edge toward the canvas, short marks and labelled long marks. */
private fun DrawScope.drawBar(scale: RulerBarScale?, horizontal: Boolean, surface: Color, line: Color, paint: android.graphics.Paint, offset: Float = 0f) {
    drawRect(surface)
    val length = if (horizontal) size.width else size.height
    val depth = if (horizontal) size.height else size.width
    if (horizontal) drawLine(line, Offset(0f, depth - .5f), Offset(length, depth - .5f), 1f)
    else drawLine(line, Offset(depth - .5f, 0f), Offset(depth - .5f, length), 1f)
    scale ?: return
    val labelled = scale.step(LABEL_GAP_PX)
    val minor = labelled / 5f
    scale.marks(offset, offset + length, minor).forEach { value ->
        val at = scale.position(value) - offset
        val long = abs(((value - scale.origin) / labelled) - Math.round((value - scale.origin) / labelled)) < 1e-3f
        val tick = if (long) depth * .55f else depth * .25f
        if (horizontal) drawLine(line, Offset(at, depth - tick), Offset(at, depth), 1f)
        else drawLine(line, Offset(depth - tick, at), Offset(depth, at), 1f)
        if (long) {
            val label = Math.round(value - scale.origin).toString()
            drawContext.canvas.nativeCanvas.apply {
                if (horizontal) drawText(label, at + 2f, paint.textSize, paint)
                else { save(); rotate(-90f, paint.textSize, at - 2f); drawText(label, paint.textSize, at - 2f, paint); restore() }
            }
        }
    }
}

private const val BAR_DP = 18
private const val LABEL_GAP_PX = 64f
private const val GUIDE_COLOR = 0xFF2A9FD6
