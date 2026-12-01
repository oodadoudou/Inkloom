package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.Paper
import kotlin.math.roundToInt

/**
 * The visible part of a page shown [zoom] times its fitted size and panned by [pan] px, along one
 * axis of [length] px: the thumb's start and length as fractions of the bar. Zoomed out, the
 * page fits and the thumb fills the bar.
 */
internal fun scrollThumb(zoom: Float, pan: Float, length: Float): Pair<Float, Float> {
    if (zoom <= 1f || length <= 0f) return 0f to 1f
    val visible = 1f / zoom
    // The page centre sits [pan] px off the window centre; the window's centre on the page moves the other way.
    val centre = (.5f - pan / (length * zoom)).coerceIn(visible / 2f, 1f - visible / 2f)
    return (centre - visible / 2f) to visible
}

/** CSP's View > Scroll bar: a bar along the bottom and the right; dragging a thumb pans the page. */
@Composable
internal fun CanvasScrollBars(zoom: Float, panX: Float, panY: Float, onPan: (Float, Float) -> Unit, modifier: Modifier = Modifier) {
    val pan by rememberUpdatedState(onPan)
    val zoomNow by rememberUpdatedState(zoom)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }; val heightPx = with(density) { maxHeight.toPx() }
        val (x, xs) = scrollThumb(zoom, panX, widthPx)
        val (y, ys) = scrollThumb(zoom, panY, heightPx)
        val shape = RoundedCornerShape(3.dp)
        Box(Modifier.align(Alignment.BottomStart).offset { androidx.compose.ui.unit.IntOffset((x * widthPx).roundToInt(), 0) }
            .padding(bottom = 2.dp).width(with(density) { (xs * widthPx).toDp() }).height(BAR_DP.dp).background(MutedInk.copy(alpha = .45f), shape)
            .pointerInput(Unit) { detectDragGestures { change, amount -> change.consume(); pan(-amount.x * zoomNow, 0f) } })
        Box(Modifier.align(Alignment.TopEnd).offset { androidx.compose.ui.unit.IntOffset(0, (y * heightPx).roundToInt()) }
            .padding(end = 2.dp).height(with(density) { (ys * heightPx).toDp() }).width(BAR_DP.dp).background(MutedInk.copy(alpha = .45f), shape)
            .pointerInput(Unit) { detectDragGestures { change, amount -> change.consume(); pan(0f, -amount.y * zoomNow) } })
    }
}

/** CSP's View > Show playback fps: while the animation plays, how many frames it showed in the last second. */
@Composable
internal fun PlaybackFps(playing: Boolean, frame: Int?, modifier: Modifier = Modifier) {
    var count by remember { mutableIntStateOf(0) }
    var shown by remember { mutableIntStateOf(0) }
    var since by remember { mutableLongStateOf(0L) }
    LaunchedEffect(frame) {
        val now = System.nanoTime()
        if (since == 0L) since = now
        count++
        if (now - since >= 1_000_000_000L) { shown = count; count = 0; since = now }
    }
    LaunchedEffect(playing) { if (!playing) { count = 0; shown = 0; since = 0L } }
    if (!playing) return
    Surface(modifier.padding(8.dp), shape = RoundedCornerShape(8.dp), color = Paper, shadowElevation = 2.dp) {
        Text("$shown fps", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 12.sp)
    }
}

private const val BAR_DP = 6
