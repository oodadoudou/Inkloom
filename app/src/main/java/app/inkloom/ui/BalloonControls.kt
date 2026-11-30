package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.inkloom.document.BalloonGeometry
import app.inkloom.document.BalloonShape
import app.inkloom.document.BalloonTail
import app.inkloom.document.PageElement
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.Sage
import kotlin.math.roundToInt

internal fun balloonIcon(shape: BalloonShape): ImageVector = when (shape) {
    BalloonShape.ELLIPSE -> InkloomIcons.BalloonEllipse
    BalloonShape.ROUNDED -> InkloomIcons.BalloonRounded
    BalloonShape.RECTANGLE -> InkloomIcons.BalloonRectangle
    BalloonShape.CLOUD -> InkloomIcons.BalloonCloud
    BalloonShape.FLASH -> InkloomIcons.BalloonFlash
    BalloonShape.CUSTOM -> InkloomIcons.Pen
}

@Composable
internal fun balloonName(shape: BalloonShape): String = when (shape) {
    BalloonShape.ELLIPSE -> tr("Ellipse balloon", "椭圆对白框")
    BalloonShape.ROUNDED -> tr("Rounded balloon", "圆角对白框")
    BalloonShape.RECTANGLE -> tr("Rectangle balloon", "矩形对白框")
    BalloonShape.CLOUD -> tr("Thought balloon", "云形对白框")
    BalloonShape.FLASH -> tr("Flash balloon", "爆炸对白框")
    BalloonShape.CUSTOM -> tr("Drawn balloon", "手绘对白框")
}

/** Plain text or one of the balloon shapes, as icon toggles; [allowNone] adds the plain text choice. */
@Composable
internal fun BalloonShapePicker(selected: BalloonShape?, allowNone: Boolean, onSelect: (BalloonShape?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (allowNone) ShapeToggle(InkloomIcons.Text, tr("Text", "文字"), selected == null) { onSelect(null) }
        BalloonShape.entries.filter { it != BalloonShape.CUSTOM }.forEach { shape ->
            ShapeToggle(balloonIcon(shape), balloonName(shape), selected == shape) { onSelect(shape) }
        }
    }
}

@Composable
private fun ShapeToggle(icon: ImageVector, description: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)
        .background(if (selected) colors.surfaceContainerHighest else colors.surface.copy(alpha = 0f), shape)
        .border(1.dp, if (selected) colors.onSurfaceVariant else colors.outline, shape)
        .semantics { contentDescription = description }) {
        Icon(icon, null, Modifier.size(20.dp))
    }
}

/** Shape, line, fill and tails of a balloon in the object properties dialog. */
@Composable
internal fun BalloonProperties(balloon: PageElement.Balloon, onChange: (PageElement.Balloon) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BalloonShapePicker(balloon.shape, allowNone = false) { shape -> shape?.let { onChange(balloon.copy(shape = it)) } }
        StudioSliderRow(tr("Line", "线宽"), balloon.lineWidth, 0f..24f, { onChange(balloon.copy(lineWidth = it)) })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Line color", "线条颜色"), Modifier.weight(1f))
            BrushColorPicker(balloon.lineArgb.toInt(), onColor = { onChange(balloon.copy(lineArgb = it.toUInt().toLong())) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Fill", "填充"), Modifier.weight(1f))
            BrushColorPicker(balloon.fillArgb.toInt(), onColor = { onChange(balloon.copy(fillArgb = it.toUInt().toLong())) })
        }
        balloon.tails.forEachIndexed { index, tail ->
            fun update(next: BalloonTail) = onChange(balloon.copy(tails = balloon.tails.mapIndexed { i, old -> if (i == index) next else old }))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioSegmented(listOf(tr("Straight", "直线"), tr("Curve", "曲线")), if (tail.curved) 1 else 0,
                    { update(tail.copy(curved = it == 1)) }, Modifier.weight(1f), label = tr("Tail", "尾巴"))
                IconButton(onClick = { onChange(balloon.copy(tails = balloon.tails.filterIndexed { i, _ -> i != index })) }, modifier = Modifier.size(36.dp)) {
                    Icon(InkloomIcons.Trash, tr("Delete tail", "删除尾巴"), Modifier.size(18.dp))
                }
            }
            StudioSliderRow(tr("Width", "宽度"), tail.baseWidth * 100f, 2f..80f, { update(tail.copy(baseWidth = it / 100f)) })
            if (tail.curved) StudioSliderRow(tr("Bend", "弯曲"), tail.bend * 100f, -60f..60f, { update(tail.copy(bend = it / 100f)) })
        }
        IconButton(onClick = { onChange(balloon.copy(tails = balloon.tails + BalloonTail(.72f, 1.35f))) }, modifier = Modifier.size(36.dp)) {
            Icon(InkloomIcons.Plus, tr("Add tail", "添加尾巴"), Modifier.size(18.dp))
        }
    }
}

/**
 * Drag handles at a selected balloon's tail tips, on a layer the size of the page ([modifier]) since
 * tips sit outside the balloon's box; a drag moves that tip and saves on release.
 */
@Composable
internal fun BalloonTailHandles(balloon: PageElement.Balloon, pageWidth: Float, pageHeight: Float, modifier: Modifier,
                                onChange: (PageElement.Balloon) -> Unit) {
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val scaleX = widthPx / pageWidth.coerceAtLeast(1f)
        val scaleY = heightPx / pageHeight.coerceAtLeast(1f)
        val handlePx = with(density) { HANDLE.toPx() }
        var dragging by remember(balloon.id) { mutableStateOf<Pair<Int, Offset>?>(null) }
        val center = Offset((balloon.x * pageWidth + balloon.width / 2f) * scaleX, (balloon.y * pageHeight + balloon.height / 2f) * scaleY)
        val tips = balloon.tails.mapIndexed { index, tail ->
            dragging?.takeIf { it.first == index }?.second ?: BalloonGeometry.tipOnPage(balloon, tail, pageWidth, pageHeight)
                .let { Offset(it.x * scaleX, it.y * scaleY) }
        }
        val guide = Sage
        Canvas(Modifier.fillMaxSize()) {
            tips.forEach { tip -> drawLine(guide, center, tip, strokeWidth = 1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f))) }
        }
        tips.forEachIndexed { index, tip ->
            Box(Modifier
                .offset { IntOffset((tip.x - handlePx / 2f).roundToInt(), (tip.y - handlePx / 2f).roundToInt()) }
                .size(HANDLE)
                .background(Paper, CircleShape)
                .border(2.dp, guide, CircleShape)
                .semantics { contentDescription = "Balloon tail $index" }
                .pointerInput(balloon, index, widthPx, heightPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var position = tips[index]
                        dragging = index to position
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            position += change.position - change.previousPosition
                            change.consume()
                            dragging = index to position
                            if (!change.pressed) break
                        }
                        dragging = null
                        val moved = balloon.tails.mapIndexed { i, tail ->
                            if (i == index) BalloonGeometry.tipFromPage(balloon, tail, position.x / scaleX, position.y / scaleY, pageWidth, pageHeight) else tail
                        }
                        if (moved != balloon.tails) onChange(balloon.copy(tails = moved))
                    }
                })
        }
    }
}

private val HANDLE = 22.dp
