package app.inkloom.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.CanvasFrame
import app.inkloom.document.CanvasFrameEdit
import app.inkloom.document.CanvasFrameHandle
import app.inkloom.document.InkPage
import app.inkloom.document.PageBackground
import app.inkloom.document.PageCropTransform
import app.inkloom.document.ViewportState
import app.inkloom.document.ViewportTransform
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.Workspace
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt

/** Where the page lies in the canvas area: [box] is its size at zoom 1, both in screen pixels. */
internal class PagePlacement(private val box: Size, private val area: Size, private val pageWidth: Float, private val pageHeight: Float, private val viewport: ViewportState) {
    fun toScreen(x: Float, y: Float): Offset {
        val (px, py) = ViewportTransform.pageToView(x / pageWidth * box.width, y / pageHeight * box.height, box.width, box.height, viewport)
        return Offset(px + (area.width - box.width) / 2f, py + (area.height - box.height) / 2f)
    }

    fun toPage(point: Offset): Offset {
        val (x, y) = ViewportTransform.screenToLocal(point.x, point.y, area.width / 2f, area.height / 2f, box.width, box.height, viewport)
        return Offset(x / box.width * pageWidth, y / box.height * pageHeight)
    }

    /** Page pixels in one screen pixel. */
    val pagePerScreen: Float get() = pageWidth / (box.width * viewport.scale).coerceAtLeast(.0001f)
}

/**
 * Changing the canvas size on the canvas: a frame with thirds whose sides and corners are dragged (inside
 * it, the frame moves), over the page and the room round it. Shift keeps the proportions, Alt grows from
 * the centre, the wheel and two fingers move the view, Enter applies and Esc leaves the canvas as it was.
 */
@Composable
internal fun CanvasFrameOverlay(page: InkPage, pageBox: Size, viewport: ViewportState, view: InkCanvasView?, busy: Boolean,
    onViewport: (ViewportState) -> Unit, onDismiss: () -> Unit, onApply: (CanvasFrame) -> Unit, modifier: Modifier = Modifier) {
    val pageWidth = PageCropTransform.visibleWidth(page).roundToInt().coerceAtLeast(1)
    val pageHeight = PageCropTransform.visibleHeight(page).roundToInt().coerceAtLeast(1)
    val whole = CanvasFrame(0, 0, pageWidth, pageHeight)
    var frame by remember(page.id, pageWidth, pageHeight) { mutableStateOf(whole) }
    var keepRatio by remember { mutableStateOf(false) }
    var fromCenter by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current; val scope = rememberCoroutineScope()
    // A number being typed counts before what is pressed next; the field hands it over when focus leaves it.
    val afterTyping: (() -> Unit) -> Unit = { next -> focus.clearFocus(); scope.launch { withFrameNanos {}; next() } }
    val finish: (Boolean) -> Unit = { apply -> if (!busy) if (apply && frame != whole) onApply(frame) else onDismiss() }
    val finishNow by rememberUpdatedState(finish)
    BackHandler { finishNow(false) }
    DisposableEffect(view) {
        val keys: (Int) -> Boolean = { code ->
            when (code) {
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> { finishNow(true); true }
                KeyEvent.KEYCODE_ESCAPE -> { finishNow(false); true }
                else -> false
            }
        }
        view?.overlayKeys = keys
        onDispose { if (view?.overlayKeys === keys) view.overlayKeys = null }
    }
    // Enter and Esc belong to the frame again once no number is being typed.
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(typing) { if (!typing) view?.requestFocus() }
    val viewportNow by rememberUpdatedState(viewport)
    val moveView by rememberUpdatedState(onViewport)
    val boxNow by rememberUpdatedState(pageBox)
    val busyNow by rememberUpdatedState(busy)
    fun placement(area: Size) = PagePlacement(boxNow, area, pageWidth.toFloat(), pageHeight.toFloat(), viewportNow)
    val paper = Color(((page.background as? PageBackground.Paper)?.colorArgb ?: 0xFFFFFFFFL).toInt())
    Box(modifier) {
        Canvas(Modifier.fillMaxSize().pointerInput(pageWidth, pageHeight, view) {
            val area = Size(size.width.toFloat(), size.height.toFloat()); val middle = Offset(area.width / 2f, area.height / 2f)
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                focus.clearFocus()
                val start = frame
                val from = placement(area).toPage(down.position)
                val handle = CanvasFrameEdit.handleAt(start, from.x, from.y, HANDLE_REACH.toPx() * placement(area).pagePerScreen)
                var moving = handle == null
                while (true) {
                    val event = awaitPointerEvent()
                    // A resting hand counts for nothing while the pen drags.
                    val pressed = event.changes.filter { it.pressed && (down.type != PointerType.Stylus || it.type == PointerType.Stylus) }
                    if (pressed.isEmpty()) { event.changes.forEach { it.consume() }; break }
                    val own = pressed.firstOrNull { it.id == down.id }
                    if (busyNow) Unit
                    else if (pressed.size > 1) {
                        // A second finger means the view: the frame goes back to where the contact found it.
                        if (!moving) { moving = true; frame = start }
                        val focus = event.calculateCentroid(useCurrent = false) - middle
                        val pan = event.calculatePan()
                        if (focus.isSpecified()) moveView(ViewportTransform.pinchByScreen(viewportNow, event.calculateZoom(), focus.x, focus.y, focus.x + pan.x, focus.y + pan.y))
                    } else if (moving) pressed.first().positionChange().let { moveView(ViewportTransform.panByScreen(viewportNow, it.x, it.y)) }
                    else if (own != null && handle != null) {
                        val held = view?.heldModifiers() ?: CanvasModifiers.NONE
                        val place = placement(area); val at = place.toPage(own.position)
                        frame = CanvasFrameEdit.dragged(start, handle, at.x - from.x, at.y - from.y,
                            keepRatio != (event.keyboardModifiers.isShiftPressed || held.shift), fromCenter != (event.keyboardModifiers.isAltPressed || held.alt),
                            pageWidth, pageHeight, SNAP_REACH.toPx() * place.pagePerScreen)
                    }
                    event.changes.forEach { it.consume() }
                }
            }
        }.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type != PointerEventType.Scroll) continue
                    val change = event.changes.firstOrNull() ?: continue
                    moveView(ViewportTransform.zoomAroundScreen(viewportNow, 1.1f.pow(-change.scrollDelta.y), change.position.x - size.width / 2f, change.position.y - size.height / 2f))
                    change.consume()
                }
            }
        }) {
            val place = PagePlacement(pageBox, size, pageWidth.toFloat(), pageHeight.toFloat(), viewport)
            fun quad(box: CanvasFrame) = Path().apply {
                listOf(box.left to box.top, box.right to box.top, box.right to box.bottom, box.left to box.bottom).forEachIndexed { index, (x, y) ->
                    place.toScreen(x.toFloat(), y.toFloat()).let { if (index == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
                }
                close()
            }
            val old = quad(whole); val now = quad(frame)
            // Room that is added shows as paper; what is cut away sinks into the surroundings.
            drawPath(Path.combine(PathOperation.Difference, now, old), paper)
            drawPath(Path.combine(PathOperation.Difference, old, now), Workspace.copy(alpha = .72f))
            drawPath(old, Color.Black.copy(alpha = .35f), style = Stroke(1.dp.toPx()))
            for (third in 1..2) {
                val x = frame.left + frame.width * third / 3f; val y = frame.top + frame.height * third / 3f
                listOf(place.toScreen(x, frame.top.toFloat()) to place.toScreen(x, frame.bottom.toFloat()),
                    place.toScreen(frame.left.toFloat(), y) to place.toScreen(frame.right.toFloat(), y)).forEach { (a, b) ->
                    // Dark and light together show on any picture.
                    drawLine(Color.Black.copy(alpha = .3f), a, b, 2.dp.toPx()); drawLine(Color.White.copy(alpha = .85f), a, b, 1.dp.toPx())
                }
            }
            drawPath(now, Color.White, style = Stroke(3.dp.toPx())); drawPath(now, FRAME_COLOR, style = Stroke(1.5.dp.toPx()))
            CanvasFrameHandle.SIDES.forEach { handle ->
                val at = place.toScreen(frame.left + frame.width * (handle.x + 1) / 2f, frame.top + frame.height * (handle.y + 1) / 2f)
                drawCircle(Color.White, 6.dp.toPx(), at); drawCircle(FRAME_COLOR, 6.dp.toPx(), at, style = Stroke(1.5.dp.toPx()))
            }
        }
        CanvasFrameBar(frame, whole, busy, keepRatio, { keepRatio = !keepRatio }, fromCenter, { fromCenter = !fromCenter },
            onSize = { width, height -> frame = CanvasFrameEdit.sized(frame, width, height, keepRatio, fromCenter) },
            onReset = { afterTyping { frame = whole } }, onFinish = { apply -> afterTyping { finishNow(apply) } }, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)
                .onFocusChanged { typing = it.hasFocus }
                .onPreviewKeyEvent { event -> (event.key == Key.Escape && event.type == KeyEventType.KeyDown).also { if (it) finishNow(false) } })
    }
}

/** The frame's size to read or type, the old size, and what Shift, Alt, Esc and Enter do, for a tablet without keys. */
@Composable
private fun CanvasFrameBar(frame: CanvasFrame, whole: CanvasFrame, busy: Boolean, keepRatio: Boolean, onKeepRatio: () -> Unit, fromCenter: Boolean, onFromCenter: () -> Unit,
    onSize: (Int?, Int?) -> Unit, onReset: () -> Unit, onFinish: (Boolean) -> Unit, modifier: Modifier) {
    fun typed(text: String) = text.trim().toFloatOrNull()?.takeIf { it.isFinite() && it >= 1f }?.roundToInt()
    Surface(modifier.widthIn(max = 640.dp), shape = RoundedCornerShape(12.dp), color = Paper, border = BorderStroke(1.dp, OutlineSoft), shadowElevation = 3.dp) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TransformField("W", frame.width.toString(), tr("Canvas width in pixels", "画布宽度（像素）")) { text -> typed(text)?.let { onSize(it, null) } }
            TransformField("H", frame.height.toString(), tr("Canvas height in pixels", "画布高度（像素）")) { text -> typed(text)?.let { onSize(null, it) } }
            TransformIcon(InkloomIcons.Link, tr("Keep proportions (Shift)", "保持比例（Shift）"), keepRatio, onClick = onKeepRatio)
            TransformIcon(InkloomIcons.Expand, tr("Resize from the center (Alt)", "从中心缩放（Alt）"), fromCenter, onClick = onFromCenter)
            TransformIcon(InkloomIcons.Reset, tr("Original size", "恢复原尺寸"), false, onClick = onReset)
            Text(tr("was ${whole.width} × ${whole.height}", "原 ${whole.width} × ${whole.height}"), Modifier.padding(horizontal = 6.dp), fontSize = 11.sp, color = MutedInk, maxLines = 1)
            if (busy) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp)
            else {
                TransformIcon(InkloomIcons.Close, tr("Cancel (Esc)", "取消（Esc）"), false) { onFinish(false) }
                TransformIcon(InkloomIcons.Check, tr("Apply (Enter)", "应用（Enter）"), false) { onFinish(true) }
            }
        }
    }
}

private fun Offset.isSpecified() = x.isFinite() && y.isFinite()

private val FRAME_COLOR = Color(0xFF396755)
private val HANDLE_REACH = 22.dp
private val SNAP_REACH = 6.dp
