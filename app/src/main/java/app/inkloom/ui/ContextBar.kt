package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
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
import app.inkloom.settings.BrushSizePresets

/**
 * Tools the context bar serves: every tool that stays current while it is used. Note, link and image
 * open their dialog at once and hand the pen back, so they have no bar. The drawing tools (pen to
 * decoration, eraser, blend) have none either, as in Clip Studio Paint: their brush, size and opacity
 * live in the pop-up their rail button opens and in the Tool property palette.
 */
internal val ContextBarTools = app.inkloom.model.EditorTool.entries.toSet() -
    setOf(app.inkloom.model.EditorTool.NOTE, app.inkloom.model.EditorTool.LINK, app.inkloom.model.EditorTool.IMAGE) -
    app.inkloom.settings.BrushToolKind.entries.map { it.engineTool }.toSet()

/** Tools the bar serves with a size and an opacity; the others show their pinned settings instead. */
internal val ContextBarSizedTools = setOf(app.inkloom.model.EditorTool.HIGHLIGHTER)

/** Tools whose chip names the current brush; the others name their sub tool. */
internal val ContextBarBrushTools = setOf(app.inkloom.model.EditorTool.LIQUIFY)

/** Test tag of the bar's tool name, which opens the tool's pop-up. */
internal const val ContextBarToolTag = "context-bar-tool"

/** The brush size range the bar spans, on a square-root curve. */
internal val ContextBarSizes = .5f..400f

/** On a pixel-art page: whole pixels and a linear bar. */
internal val ContextBarPixelSizes = 1f..32f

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
    /** The user's one-tap sizes, for this kind of page, and where an edited list goes. */
    sizePresets: List<Float> = BrushSizePresets.defaults(pixelSizes),
    onSizePresets: (List<Float>) -> Unit = {},
    /** The tool's own controls, after the size and opacity. */
    extra: @Composable () -> Unit = {},
    /** Where the tool's name sits in its window, for the brush pop-up it opens. */
    onToolNameBounds: (Rect) -> Unit = {},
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
            Row(Modifier.height(36.dp).widthIn(max = 160.dp).onGloballyPositioned { onToolNameBounds(it.boundsInWindow()) }
                .testTag(ContextBarToolTag).clip(RoundedCornerShape(8.dp)).background(SageContainer)
                .clickable(onClick = onToolName).padding(start = 6.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(toolIcon, null, Modifier.size(20.dp), tint = Ink)
                Text(toolName, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (sizeAndOpacity && pixelSizes) ValueBar(tr("Size", "大小"), size.coerceIn(ContextBarPixelSizes), ContextBarPixelSizes,
                { onSize(kotlin.math.round(it)) }, Modifier.width(168.dp), format = { "${kotlin.math.round(it).toInt()} px" },
                onChangeFinished = onChangeFinished, height = 36.dp)
            else if (sizeAndOpacity) ValueBar(tr("Size", "大小"), size, ContextBarSizes, onSize, Modifier.width(168.dp),
                format = BrushLength, onChangeFinished = onChangeFinished,
                height = 36.dp, toFraction = { ValueBarMath.sqrtFraction(it, ContextBarSizes) },
                fromFraction = { ValueBarMath.sqrtValue(it, ContextBarSizes) })
            if (sizeAndOpacity) ValueBar(tr("Opacity", "不透明度"), opacity * 100f, 5f..100f, { onOpacity(it / 100f) }, Modifier.width(150.dp),
                format = { "${it.toInt()}%" }, onChangeFinished = onChangeFinished, height = 36.dp)
            extra()
            if (sizeAndOpacity) Box(Modifier.width(1.dp).height(24.dp).background(OutlineSoft))
            if (sizeAndOpacity) SizePresetDots(size, BrushSizePresets.normalize(sizePresets, pixelSizes), pixelSizes,
                onPick = { onSize(it); onChangeFinished() }, onPresets = onSizePresets, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(2.dp))
        }
    }
}

/** "12 px", or "2.5 px" for a size between whole pixels; in millimetres when Unit of length is mm. */
internal fun sizePresetLabel(preset: Float, pixel: Boolean = false): String = if (DisplayUnits.lengthUnit() == DisplayUnits.MM) (if (pixel) DisplayUnits.length(preset) else DisplayUnits.brushLength(preset))
    else (if (preset % 1f == 0f) preset.toInt().toString() else "%.1f".format(java.util.Locale.ROOT, preset)) + " px"

/**
 * The one-tap sizes: a tap sets the size; a long press offers Set to current size and Remove; a
 * trailing plus adds the current size while there is room and it is not already a preset.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SizePresetDots(
    size: Float,
    presets: List<Float>,
    pixel: Boolean,
    onPick: (Float) -> Unit,
    onPresets: (List<Float>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuFor by remember { mutableStateOf<Float?>(null) }
    val actionsLabel = tr("Size preset actions", "大小预设操作")
    val addDescription = tr("Add current size", "添加当前大小")
    Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { preset ->
            val selected = BrushSizePresets.matches(size, preset, pixel)
            val label = sizePresetLabel(preset, pixel)
            val description = tr("Size $label", "大小 $label")
            Box {
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) SageContainer else Color.Transparent)
                    .combinedClickable(onLongClickLabel = actionsLabel, onLongClick = { menuFor = preset }) { onPick(preset) }
                    .semantics { contentDescription = description; this.selected = selected },
                    contentAlignment = Alignment.Center) {
                    val dot = (4f + kotlin.math.sqrt(if (pixel) preset * 3f else preset) * 2f).coerceAtMost(18f)
                    Box(Modifier.size(dot.dp).clip(CircleShape).background(Ink))
                }
                DropdownMenu(expanded = menuFor == preset, onDismissRequest = { menuFor = null }, shape = RoundedCornerShape(10.dp)) {
                    StudioMenuItem(text = { Text(tr("Set to current size", "设为当前大小")) }, enabled = !selected, onClick = {
                        menuFor = null; onPresets(BrushSizePresets.replace(presets, preset, size, pixel))
                    })
                    StudioMenuItem(text = { Text(tr("Remove", "移除")) }, enabled = BrushSizePresets.canRemove(presets), onClick = {
                        menuFor = null; onPresets(BrushSizePresets.remove(presets, preset, pixel))
                    })
                }
            }
        }
        if (BrushSizePresets.canAdd(presets, size, pixel)) Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
            .clickable { onPresets(BrushSizePresets.add(presets, size, pixel)) }.semantics { contentDescription = addDescription },
            contentAlignment = Alignment.Center) {
            Icon(InkloomIcons.Plus, null, Modifier.size(16.dp), tint = MutedInk)
        }
    }
}
