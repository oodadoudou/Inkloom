package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.inkloom.document.PageElement
import app.inkloom.document.TextElementLayout
import app.inkloom.document.TextLook
import app.inkloom.settings.TextToolMore
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.Sage
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Where a handle of a text's box sits, in box-local units of half the width and height. */
private enum class TextHandle(val sx: Int, val sy: Int) {
    TOP_LEFT(-1, -1), TOP_RIGHT(1, -1), BOTTOM_RIGHT(1, 1), BOTTOM_LEFT(-1, 1),
    TOP(0, -1), BOTTOM(0, 1), LEFT(-1, 0), RIGHT(1, 0), ROTATE(0, -1);
    val corner: Boolean get() = sx != 0 && sy != 0
}

/** The geometry of CSP's text Transform handles, in page units. */
internal object TextTransformGeometry {
    const val MIN_SIDE = 8f

    private fun center(t: PageElement.Text, pageWidth: Float, pageHeight: Float) = Offset(t.x * pageWidth + t.width / 2f, t.y * pageHeight + t.height / 2f)

    /** Box-local ([x], [y]) on the page, turned with the text. */
    fun toPage(t: PageElement.Text, pageWidth: Float, pageHeight: Float, x: Float, y: Float): Offset {
        val a = Math.toRadians(t.rotationDegrees.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        return center(t, pageWidth, pageHeight) + Offset(x * c - y * s, x * s + y * c)
    }

    private fun toLocal(t: PageElement.Text, vector: Offset): Offset {
        val a = Math.toRadians(-t.rotationDegrees.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        return Offset(vector.x * c - vector.y * s, vector.x * s + vector.y * c)
    }

    /**
     * The text after its corner ([sx], [sy]) was dragged to [point]: the opposite corner stays put, and the
     * letters scale with the box (the size by the height, or by the width in vertical text, the ratio by the rest).
     */
    fun scaled(t: PageElement.Text, pageWidth: Float, pageHeight: Float, sx: Int, sy: Int, point: Offset, keepAspect: Boolean): PageElement.Text {
        val fixed = toPage(t, pageWidth, pageHeight, -sx * t.width / 2f, -sy * t.height / 2f)
        val local = toLocal(t, point - fixed)
        var fx = (sx * local.x).coerceAtLeast(MIN_SIDE) / t.width.coerceAtLeast(1f)
        var fy = (sy * local.y).coerceAtLeast(MIN_SIDE) / t.height.coerceAtLeast(1f)
        if (keepAspect) { val f = maxOf(fx, fy); fx = f; fy = f }
        val width = t.width * fx; val height = t.height * fy
        val a = Math.toRadians(t.rotationDegrees.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val hx = sx * width / 2f; val hy = sy * height / 2f
        val center = fixed + Offset(hx * c - hy * s, hx * s + hy * c)
        val size = if (t.vertical) fx else fy
        val across = if (t.vertical) fy / fx else fx / fy
        val range = TextElementLayout.RATIO_RANGE
        return t.copy(x = (center.x - width / 2f) / pageWidth, y = (center.y - height / 2f) / pageHeight, width = width, height = height,
            textSize = t.textSize * size, styles = t.styles.map { it.copy(size = it.size?.times(size)) },
            horizontalRatio = if (t.vertical) t.horizontalRatio else (t.horizontalRatio * across).coerceIn(range),
            verticalRatio = if (t.vertical) (t.verticalRatio * across).coerceIn(range) else t.verticalRatio)
    }

    /** The text turned so its top faces [point]. */
    fun rotated(t: PageElement.Text, pageWidth: Float, pageHeight: Float, point: Offset): PageElement.Text {
        val v = point - center(t, pageWidth, pageHeight)
        val degrees = Math.toDegrees(atan2(v.y, v.x).toDouble()).toFloat() + 90f
        return t.copy(rotationDegrees = ((degrees + 180f) % 360f + 360f) % 360f - 180f)
    }

    /** The text skewed by an edge handle ([sx], [sy]) dragged by [moved] on the page from [start]. */
    fun skewed(start: PageElement.Text, sx: Int, sy: Int, moved: Offset): PageElement.Text {
        val local = toLocal(start, moved)
        val limit = TextLook.SKEW_LIMIT
        return if (sy != 0) {
            val degrees = Math.toDegrees(atan((sy * -local.x / start.height.coerceAtLeast(1f)).toDouble())).toFloat()
            start.copy(skewDegrees = (start.skewDegrees + degrees).coerceIn(-limit, limit))
        } else {
            val degrees = Math.toDegrees(atan((sx * local.y / start.width.coerceAtLeast(1f)).toDouble())).toFloat()
            start.copy(look = start.look.copy(verticalSkewDegrees = (start.look.verticalSkewDegrees + degrees).coerceIn(-limit, limit)))
        }
    }
}

/**
 * CSP's text Transform handles on a selected text, on a layer the size of the page ([modifier]): corners
 * scale, the knob above the top edge rotates, edge handles skew, as [more]'s Mode allows. Saves on release.
 */
@Composable
internal fun TextTransformHandles(text: PageElement.Text, pageWidth: Float, pageHeight: Float, more: TextToolMore, modifier: Modifier,
                                  onChange: (PageElement.Text) -> Unit) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val scale = with(density) { maxWidth.toPx() }.coerceAtLeast(1f) / pageWidth.coerceAtLeast(1f)
        val scaleY = with(density) { maxHeight.toPx() }.coerceAtLeast(1f) / pageHeight.coerceAtLeast(1f)
        val handlePx = with(density) { TRANSFORM_HANDLE.toPx() }
        val knobPage = with(density) { KNOB_REACH.toPx() } / scale
        var draft by remember(text) { mutableStateOf<PageElement.Text?>(null) }
        val shown = draft ?: text
        fun onScreen(p: Offset) = Offset(p.x * scale, p.y * scaleY)
        fun at(handle: TextHandle): Offset = onScreen(when (handle) {
            TextHandle.ROTATE -> TextTransformGeometry.toPage(shown, pageWidth, pageHeight, 0f, -shown.height / 2f - knobPage)
            else -> TextTransformGeometry.toPage(shown, pageWidth, pageHeight, handle.sx * shown.width / 2f, handle.sy * shown.height / 2f)
        })
        val handles = TextHandle.entries.filter { h ->
            when {
                h == TextHandle.ROTATE -> more.transformMode.rotates
                h.corner -> more.transformMode.scales
                else -> more.transformMode.skews
            }
        }
        val guide = Sage
        if (draft != null || more.transformMode.rotates) Canvas(Modifier.fillMaxSize()) {
            val corners = listOf(TextHandle.TOP_LEFT, TextHandle.TOP_RIGHT, TextHandle.BOTTOM_RIGHT, TextHandle.BOTTOM_LEFT).map(::at)
            if (draft != null) drawPath(Path().apply { moveTo(corners[0].x, corners[0].y); corners.drop(1).forEach { lineTo(it.x, it.y) }; close() },
                guide, style = Stroke(1.5.dp.toPx()))
            if (more.transformMode.rotates) drawLine(guide, at(TextHandle.TOP), at(TextHandle.ROTATE), strokeWidth = 1.5.dp.toPx())
        }
        handles.forEach { handle ->
            val p = at(handle)
            Box(Modifier
                .offset { IntOffset((p.x - handlePx / 2f).roundToInt(), (p.y - handlePx / 2f).roundToInt()) }
                .size(TRANSFORM_HANDLE)
                .background(Paper, RoundedCornerShape(6.dp))
                .border(2.dp, guide, RoundedCornerShape(6.dp))
                .semantics { contentDescription = "Text handle ${handle.name}" }
                .pointerInput(text, handle, more.keepAspect, scale, scaleY) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var screen = p
                        val origin = p
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            screen += change.position - change.previousPosition
                            change.consume()
                            val page = Offset(screen.x / scale, screen.y / scaleY)
                            draft = when {
                                handle == TextHandle.ROTATE -> TextTransformGeometry.rotated(text, pageWidth, pageHeight, page)
                                handle.corner -> TextTransformGeometry.scaled(text, pageWidth, pageHeight, handle.sx, handle.sy, page, more.keepAspect)
                                else -> TextTransformGeometry.skewed(text, handle.sx, handle.sy, Offset((screen.x - origin.x) / scale, (screen.y - origin.y) / scaleY))
                            }
                            if (!change.pressed) break
                        }
                        draft?.takeIf { it != text }?.let(onChange)
                        draft = null
                    }
                })
        }
    }
}

private val TRANSFORM_HANDLE = 20.dp
private val KNOB_REACH = 28.dp
