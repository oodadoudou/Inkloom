package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import app.inkloom.model.ImportedBrush
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import app.inkloom.settings.BrushPopupSettings
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/**
 * The list and the settings, split by a divider the user drags: side by side, or stacked (list above)
 * in a narrow pop-up, where the settings can fold to their header.
 */
@Composable
internal fun BrushPopupPanes(
    stacked: Boolean,
    split: Float,
    collapsed: Boolean,
    onCollapsed: (Boolean) -> Unit,
    onSplit: (Float) -> Unit,
    onSplitDone: () -> Unit,
    list: @Composable (Modifier) -> Unit,
    settings: @Composable (Modifier) -> Unit,
    collapsedHeader: @Composable (Modifier) -> Unit,
) {
    var extent by remember { mutableStateOf(0f) }
    val minPane = with(LocalDensity.current) {
        (if (stacked) BrushPopupGeometry.MIN_PANE_HEIGHT_DP else BrushPopupGeometry.MIN_PANE_WIDTH_DP).dp.toPx()
    }
    val current by rememberUpdatedState(split)
    val divider: @Composable () -> Unit = {
        PaneDivider(stacked, current, onDrag = { delta -> onSplit(BrushPopupGeometry.dragSplit(current, delta, extent, minPane)) },
            onDone = onSplitDone, onSet = { onSplit(BrushPopupGeometry.clampSplit(it, extent, minPane)); onSplitDone() },
            folded = collapsed.takeIf { stacked }, onFold = { onCollapsed(!collapsed) })
    }
    if (stacked) Column(Modifier.fillMaxSize().onSizeChanged { extent = it.height.toFloat() }) {
        list(Modifier.fillMaxWidth().weight(if (collapsed) 1f else split))
        divider()
        if (collapsed) collapsedHeader(Modifier.fillMaxWidth().height(40.dp))
        else settings(Modifier.fillMaxWidth().weight(1f - split))
    } else Row(Modifier.fillMaxSize().onSizeChanged { extent = it.width.toFloat() }) {
        list(Modifier.fillMaxHeight().weight(split))
        divider()
        settings(Modifier.fillMaxHeight().weight(1f - split))
    }
}

/** The draggable line between the panes; in a stacked pop-up it also folds the settings ([folded] non-null). */
@Composable
private fun PaneDivider(stacked: Boolean, split: Float, onDrag: (Float) -> Unit, onDone: () -> Unit, onSet: (Float) -> Unit,
                        folded: Boolean?, onFold: () -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    val drag = rememberDraggableState(onDrag)
    val label = tr("Resize brush pop-up panes", "调整笔刷弹窗分栏")
    val handle = Modifier.semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo(split, BrushPopupSettings.splitRange)
        setProgress { value -> if (value.isFinite()) { onSet(value); true } else false }
    }.draggable(drag, if (stacked) Orientation.Vertical else Orientation.Horizontal, enabled = folded != true,
        onDragStarted = { dragging = true }, onDragStopped = { dragging = false; onDone() })
    val line = if (dragging) Ink else OutlineSoft
    if (!stacked) Box(handle.width(12.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(line))
    } else Box(Modifier.fillMaxWidth().height(28.dp)) {
        Box(handle.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
        }
        if (folded != null) IconButton(onClick = onFold, modifier = Modifier.align(Alignment.CenterEnd).size(28.dp)) {
            Icon(if (folded) InkloomIcons.ChevronUp else InkloomIcons.ChevronDown,
                if (folded) tr("Show brush settings", "显示笔刷设置") else tr("Fold brush settings", "收起笔刷设置"),
                Modifier.size(16.dp), tint = MutedInk)
        }
    }
}

/** Turns the pop-up into the Brushes window, which stays open while drawing. */
@Composable
internal fun PinToWindowButton(description: String? = null, onPin: () -> Unit) {
    IconButton(onClick = onPin, modifier = Modifier.size(32.dp)) {
        Icon(InkloomIcons.Pin, description ?: tr("Keep brushes open", "固定笔刷窗口"), Modifier.size(18.dp), tint = Ink)
    }
}

/** The corner the pop-up grows from; drags report dp. */
@Composable
internal fun ResizeGrip(grip: BrushPopupGrip, modifier: Modifier, onStart: () -> Unit, onDrag: (Float, Float) -> Unit, onDone: () -> Unit) {
    val density = LocalDensity.current.density
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    val label = tr("Resize brush pop-up", "调整笔刷弹窗大小")
    Canvas(modifier.size(20.dp).semantics { contentDescription = label }.pointerInput(grip) {
        detectDragGestures(onDragStart = { start() }, onDragEnd = { done() }, onDragCancel = { done() }) { change, amount ->
            change.consume(); move(amount.x / density, amount.y / density)
        }
    }) {
        // Two short strokes across the corner, mirrored to whichever corner it is.
        fun point(x: Float, y: Float) = Offset(if (grip.left) size.width - x else x, if (grip.top) size.height - y else y)
        val stroke = 1.dp.toPx()
        listOf(.45f, .75f).forEach { reach ->
            drawLine(MutedInk, point(size.width * (1f - reach), size.height * .9f), point(size.width * .9f, size.height * (1f - reach)), stroke)
        }
    }
}

/** The folded settings: the current brush's stroke and name, or the tool's name; a tap unfolds them. */
@Composable
internal fun BrushPopupCollapsedHeader(brush: ImportedBrush?, toolName: String, modifier: Modifier, onExpand: () -> Unit) {
    val description = tr("Show brush settings", "显示笔刷设置")
    Row(modifier.clickable(role = Role.Button, onClickLabel = description, onClick = onExpand).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (brush != null) BrushStrokePreview(brush, LocalUiLanguage.current, Modifier.size(56.dp, 28.dp))
        Text(brush?.name ?: toolName, Modifier.weight(1f).padding(horizontal = 8.dp), color = Ink, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal fun BrushPopupGrip.alignment(): Alignment = when {
    left && top -> AbsoluteAlignment.TopLeft
    left -> AbsoluteAlignment.BottomLeft
    top -> AbsoluteAlignment.TopRight
    else -> AbsoluteAlignment.BottomRight
}
