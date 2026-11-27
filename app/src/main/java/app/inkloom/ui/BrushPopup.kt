package app.inkloom.ui

import android.view.View
import androidx.activity.compose.BackHandler
import android.view.ViewTreeObserver
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper

private val PopupShape = RoundedCornerShape(12.dp)
private val AnchorGap = 4.dp
private val FrameMargin = 8.dp
private val MinimumSize = 240.dp

/** Test tag of the brush pop-up's frame. */
internal const val BrushPopupTag = "brush-popup"

/** Test tag of the pop-up every other tool opens: its sub tools and their settings. */
internal const val ToolPopupTag = "tool-popup"

/** What fills the pop-up: the brush list (with the pin action for its header), the settings, and their collapsed header. */
internal class BrushPopupContent(
    val list: @Composable (group: String?, pin: @Composable () -> Unit, modifier: Modifier) -> Unit,
    val settings: @Composable (Modifier) -> Unit,
    val collapsedHeader: @Composable (Modifier) -> Unit,
)

/**
 * The brush pop-up, as Clip Studio Paint's pop-up Tool Group and Tool Settings: the brush list and
 * the current brush's settings in one window beside the button that opened it. It does not take the
 * pen: a stroke on the canvas both draws and closes it, as does a tap anywhere outside. It takes the
 * keyboard only while one of its fields is being typed in. [onPin] receives the pop-up's bounds in
 * its window (px) when the user turns it into the Brushes window.
 */
@Composable
internal fun BrushPopup(
    state: BrushPopupState,
    saved: BrushPopupSize,
    onSaved: (BrushPopupSize) -> Unit,
    onPin: (IntRect) -> Unit,
    content: BrushPopupContent,
    /** The pop-up's name for accessibility; the brushes' when null. */
    title: String? = null,
    tag: String = BrushPopupTag,
    pinDescription: String? = null,
) {
    val request = state.request ?: return
    // Unless typing, the pop-up has no keyboard focus, so back reaches the editor: close it from there.
    BackHandler(onBack = state::close)
    val hostView = LocalView.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    var visible by remember { mutableStateOf(visibleFrame(hostView)) }
    TrackVisibleFrame(hostView) { visible = visibleFrame(hostView) }
    var draft by remember { mutableStateOf<BrushPopupSize?>(null) }
    val shown = draft ?: saved
    val gap = with(density) { AnchorGap.roundToPx() }
    val margin = with(density) { FrameMargin.roundToPx() }
    val minimum = with(density) { MinimumSize.roundToPx() }.let { IntSize(it, it) }
    val size = BrushPopupGeometry.size(shown.pixels(density), request.anchor, visible, request.side, gap, margin, minimum)
    val offset = BrushPopupGeometry.position(request.anchor, visible, size, request.side, layoutDirection, gap, margin)
    val grip = BrushPopupGeometry.grip(offset, size, request.anchor, layoutDirection)
    val positioner = remember(hostView, request, visible, gap, margin) { BrushPopupPositioner(hostView, request, gap, margin) }
    var typing by remember { mutableStateOf(false) }
    Popup(popupPositionProvider = positioner, onDismissRequest = state::dismiss,
        properties = PopupProperties(focusable = typing, dismissOnBackPress = true, dismissOnClickOutside = true)) {
        // The keyboard asked for while the window could not take it: ask again once it can.
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(typing) { if (typing) { kotlinx.coroutines.delay(80); keyboard?.show() } }
        TrackVisibleFrame(LocalView.current) { visible = visibleFrame(hostView) }
        val paneName = title ?: tr("Brushes", "笔刷")
        val widthDp = with(density) { size.width.toDp() }
        val heightDp = with(density) { size.height.toDp() }
        Surface(shape = PopupShape, color = Paper, shadowElevation = 8.dp,
            modifier = Modifier.size(widthDp, heightDp).border(1.dp, OutlineSoft, PopupShape)
                .semantics { paneTitle = paneName }.testTag(tag).onFocusChanged { typing = it.hasFocus }) {
            Box {
                val split = BrushPopupGeometry.clampSplit(shown.split, if (BrushPopupGeometry.stacked(widthDp.value)) size.height.toFloat() else size.width.toFloat(),
                    with(density) { (if (BrushPopupGeometry.stacked(widthDp.value)) BrushPopupGeometry.MIN_PANE_HEIGHT_DP else BrushPopupGeometry.MIN_PANE_WIDTH_DP).dp.toPx() })
                BrushPopupPanes(
                    stacked = BrushPopupGeometry.stacked(widthDp.value), split = split,
                    collapsed = state.settingsCollapsed, onCollapsed = { state.settingsCollapsed = it },
                    onSplit = { draft = shown.copy(split = it) }, onSplitDone = { draft?.let(onSaved); draft = null },
                    list = { modifier -> content.list(request.group, { PinToWindowButton(pinDescription) { onPin(IntRect(offset, size)) } }, modifier) },
                    settings = content.settings, collapsedHeader = content.collapsedHeader,
                )
                ResizeGrip(grip, Modifier.align(grip.alignment()),
                    onStart = { draft = BrushPopupSize(widthDp.value, heightDp.value, split) },
                    onDrag = { dx, dy -> draft = draft?.let { current ->
                        val (w, h) = BrushPopupGeometry.resized(current.widthDp, current.heightDp, dx, dy, grip)
                        current.copy(widthDp = w, heightDp = h)
                    } },
                    onDone = { draft?.let(onSaved); draft = null })
            }
        }
    }
}

private fun BrushPopupSize.pixels(density: Density): IntSize = with(density) { IntSize(widthDp.dp.roundToPx(), heightDp.dp.roundToPx()) }

/** The visible part of [view]'s window, in the space its pop-ups are placed in. */
private fun visibleFrame(view: View): IntRect =
    popupFrame(view, IntSize(view.rootView.width, view.rootView.height)).visibleBounds

/** Calls [onChange] whenever [view]'s window lays out again: a resize, split screen, or the keyboard opening. */
@Composable
private fun TrackVisibleFrame(view: View, onChange: () -> Unit) {
    DisposableEffect(view) {
        val listener = ViewTreeObserver.OnGlobalLayoutListener { onChange() }
        val observer = view.viewTreeObserver
        observer.addOnGlobalLayoutListener(listener)
        onDispose {
            val alive = if (observer.isAlive) observer else view.viewTreeObserver
            alive.removeOnGlobalLayoutListener(listener)
        }
    }
}

/** Places the pop-up from the frame at placing time, so a popup in a popup and the keyboard are both accounted for. */
private class BrushPopupPositioner(
    private val hostView: View,
    private val request: BrushPopupRequest,
    private val gap: Int,
    private val margin: Int,
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val frame = popupFrame(hostView, windowSize)
        val anchor = request.anchor.translate(frame.anchorOffset)
        return BrushPopupGeometry.position(anchor, frame.visibleBounds, popupContentSize, request.side, layoutDirection, gap, margin)
    }
}
