package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Chrome
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** Tools whose options are a size and an opacity: the ones the context bar serves. */
internal val ContextBarTools = setOf(app.inkloom.model.EditorTool.PEN, app.inkloom.model.EditorTool.HIGHLIGHTER,
    app.inkloom.model.EditorTool.ERASER, app.inkloom.model.EditorTool.SMUDGE, app.inkloom.model.EditorTool.GRADIENT)

/** Tools the bar serves with a size and an opacity; the others bring their own controls. */
internal val ContextBarSizedTools = ContextBarTools - app.inkloom.model.EditorTool.GRADIENT

/** Brush sizes the context bar offers as one-tap dots. */
internal val ContextBarSizePresets = listOf(3f, 6f, 12f, 24f, 48f)

/** The brush size range the bar spans, on a square-root curve. */
internal val ContextBarSizes = .5f..400f

/** On a pixel-art page: whole pixels, a linear bar and the sizes pixel artists reach for. */
internal val ContextBarPixelSizes = 1f..32f
internal val ContextBarPixelPresets = listOf(1f, 2f, 4f, 8f, 16f)

/** Where the context bar may sit: offsets in dp from its home at the bottom centre of the canvas area. */
internal object ContextBarPlacement {
    /** The gap kept from the area's edges, the bar's home being this far above the bottom. */
    const val MARGIN_DP = 16f
    /** Released this close to the centre line, the bar centres itself. */
    const val SNAP_DP = 24f

    /** [x], [y] kept so the whole bar stays inside an area [areaWidth] by [areaHeight]. */
    fun bounded(x: Float, y: Float, areaWidth: Float, areaHeight: Float, barWidth: Float, barHeight: Float): Pair<Float, Float> {
        val reachX = ((areaWidth - barWidth) / 2f - MARGIN_DP).coerceAtLeast(0f)
        val reachY = (areaHeight - barHeight - 2f * MARGIN_DP).coerceAtLeast(0f)
        return x.coerceIn(-reachX, reachX) to y.coerceIn(-reachY, 0f)
    }

    /** The place kept after a drag: bounded, and centred when released near the centre line. */
    fun released(x: Float, y: Float, areaWidth: Float, areaHeight: Float, barWidth: Float, barHeight: Float): Pair<Float, Float> {
        val (bx, by) = bounded(x, y, areaWidth, areaHeight, barWidth, barHeight)
        return (if (kotlin.math.abs(bx) < SNAP_DP) 0f else bx) to by
    }
}

/**
 * The context bar: the current tool's options, floating over the canvas. A grip at its start drags it
 * anywhere ([onDrag] in px, [onDragEnd] to keep the place); the tool's name opens its library.
 */
@Composable
internal fun ContextBar(
    toolIcon: ImageVector,
    toolName: String,
    onToolName: () -> Unit,
    size: Float,
    onSize: (Float) -> Unit,
    opacity: Float,
    onOpacity: (Float) -> Unit,
    onChangeFinished: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    locked: Boolean,
    modifier: Modifier = Modifier,
    sizeAndOpacity: Boolean = true,
    /** Whole-pixel sizes for a pixel-art page. */
    pixelSizes: Boolean = false,
    /** The tool's own controls, after the size and opacity. */
    extra: @Composable () -> Unit = {},
) {
    val drag by rememberUpdatedState(onDrag)
    val dragEnd by rememberUpdatedState(onDragEnd)
    val moveDescription = tr("Move tool options", "移动工具选项")
    Surface(modifier, shape = RoundedCornerShape(12.dp), color = Chrome, border = androidx.compose.foundation.BorderStroke(1.dp, OutlineSoft), shadowElevation = 6.dp) {
        Row(Modifier.height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(20.dp, 36.dp).semantics { contentDescription = moveDescription }
                .pointerInput(locked) { if (!locked) detectDragGestures(onDragEnd = { dragEnd() }) { change, amount -> change.consume(); drag(amount.x, amount.y) } },
                contentAlignment = Alignment.Center) {
                Icon(InkloomIcons.Grip, null, Modifier.size(16.dp), tint = MutedInk)
            }
            Row(Modifier.height(36.dp).widthIn(max = 160.dp).clip(RoundedCornerShape(8.dp)).background(SageContainer)
                .clickable(onClick = onToolName).padding(start = 6.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(toolIcon, null, Modifier.size(20.dp), tint = Ink)
                Text(toolName, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (sizeAndOpacity && pixelSizes) ValueBar(tr("Size", "大小"), size.coerceIn(ContextBarPixelSizes), ContextBarPixelSizes,
                { onSize(kotlin.math.round(it)) }, Modifier.width(168.dp), format = { "${kotlin.math.round(it).toInt()} px" },
                onChangeFinished = onChangeFinished, height = 36.dp)
            else if (sizeAndOpacity) ValueBar(tr("Size", "大小"), size, ContextBarSizes, onSize, Modifier.width(168.dp),
                format = { (if (it < 10f) "%.1f".format(it) else it.toInt().toString()) + " px" }, onChangeFinished = onChangeFinished,
                height = 36.dp, toFraction = { ValueBarMath.sqrtFraction(it, ContextBarSizes) },
                fromFraction = { ValueBarMath.sqrtValue(it, ContextBarSizes) })
            if (sizeAndOpacity) ValueBar(tr("Opacity", "不透明度"), opacity * 100f, 5f..100f, { onOpacity(it / 100f) }, Modifier.width(150.dp),
                format = { "${it.toInt()}%" }, onChangeFinished = onChangeFinished, height = 36.dp)
            extra()
            if (sizeAndOpacity) Box(Modifier.width(1.dp).height(24.dp).background(OutlineSoft))
            if (sizeAndOpacity) (if (pixelSizes) ContextBarPixelPresets else ContextBarSizePresets).forEach { preset ->
                val selected = kotlin.math.abs(size - preset) < .5f
                val description = tr("Size ${preset.toInt()} px", "大小 ${preset.toInt()} px")
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) SageContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSize(preset); onChangeFinished() }.semantics { contentDescription = description; this.selected = selected },
                    contentAlignment = Alignment.Center) {
                    val dot = (4f + kotlin.math.sqrt(if (pixelSizes) preset * 3f else preset) * 2f).coerceAtMost(18f)
                    Box(Modifier.size(dot.dp).clip(CircleShape).background(Ink))
                }
            }
            Spacer(Modifier.width(2.dp))
        }
    }
}
