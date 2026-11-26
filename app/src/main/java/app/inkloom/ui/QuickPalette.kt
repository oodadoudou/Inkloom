package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Chrome
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** A finger on the canvas driving the quick palette, in window pixels. */
data class QuickPaletteContact(val phase: Phase, val x: Float, val y: Float) {
    enum class Phase { OPEN, MOVE, RELEASE }
}

/** One slice of the quick palette. */
internal data class QuickPaletteItem(val icon: ImageVector, val name: String, val selected: Boolean = false, val onPick: () -> Unit)

/** The geometry of the quick palette, apart from Compose so it can be tested. */
internal object QuickPaletteMath {
    /** Distance in dp from the centre to each slice's middle. */
    const val RING_DP = 76f
    /** Slice buttons, square, in dp. */
    const val BUTTON_DP = 44f
    /** Within this distance of the centre nothing is chosen, so a hold released in place keeps the palette open. */
    const val DEAD_DP = 28f

    /** The palette's whole extent from its centre, in dp. */
    const val REACH_DP = RING_DP + BUTTON_DP / 2f + 8f

    /** The slice under ([dx], [dy]) from the centre (any unit, with [dead] in the same), slices clockwise from the top. */
    fun slice(dx: Float, dy: Float, count: Int, dead: Float): Int? {
        if (count <= 0 || hypot(dx, dy) < dead) return null
        val degrees = (Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())) + 360.0) % 360.0
        return ((degrees + 180.0 / count) / (360.0 / count)).toInt() % count
    }

    /** Offset of slice [index] of [count] from the centre, in dp. */
    fun position(index: Int, count: Int): Pair<Float, Float> {
        val radians = Math.toRadians(index * 360.0 / count)
        return (sin(radians) * RING_DP).toFloat() to (-cos(radians) * RING_DP).toFloat()
    }

    /** The centre moved, if needed, so the whole palette fits in an area [width] by [height] (dp). */
    fun centred(x: Float, y: Float, width: Float, height: Float): Pair<Float, Float> {
        fun fit(value: Float, size: Float) = if (size <= 2f * REACH_DP) size / 2f else value.coerceIn(REACH_DP, size - REACH_DP)
        return fit(x, width) to fit(y, height)
    }
}

/**
 * The radial quick palette, opened by holding a finger on the canvas. Slide onto a slice and lift to
 * pick it; lift in the middle and it stays open for a tap. A tap outside closes it.
 */
@Composable
internal fun QuickPalette(
    centerX: Float,
    centerY: Float,
    items: List<QuickPaletteItem>,
    highlighted: Int?,
    color: Int,
    onDismiss: () -> Unit,
    closeDescription: String,
) {
    val density = LocalDensity.current.density
    Box(Modifier.fillMaxSize().zIndex(300f).semantics { contentDescription = closeDescription }
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume(); onDismiss() } })
    val reach = QuickPaletteMath.REACH_DP
    Box(Modifier.zIndex(301f).offset { IntOffset(((centerX - reach) * density).roundToInt(), ((centerY - reach) * density).roundToInt()) }
        .size((reach * 2).dp).shadow(10.dp, CircleShape).clip(CircleShape).background(Chrome).border(1.dp, OutlineSoft, CircleShape)) {
        // The current colour in the middle; tapping it closes the palette.
        Box(Modifier.align(Alignment.Center).size(28.dp).clip(CircleShape).background(Color(color)).border(2.dp, OutlineSoft, CircleShape)
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume(); onDismiss() } })
        items.forEachIndexed { index, item ->
            val (dx, dy) = QuickPaletteMath.position(index, items.size)
            val half = QuickPaletteMath.BUTTON_DP / 2f
            val lit = index == highlighted
            val shape = RoundedCornerShape(8.dp)
            Box(Modifier.offset { IntOffset(((reach + dx - half) * density).roundToInt(), ((reach + dy - half) * density).roundToInt()) }
                .size(QuickPaletteMath.BUTTON_DP.dp).clip(shape)
                .background(when { lit -> Accent.copy(alpha = .28f); item.selected -> SageContainer; else -> Color.Transparent })
                .semantics { contentDescription = item.name; selected = item.selected; onClick { item.onPick(); true } }
                .pointerInput(item) { awaitEachGesture { awaitFirstDown().consume(); item.onPick() } },
                contentAlignment = Alignment.Center) {
                HoverTooltip(item.name) { Icon(item.icon, null, Modifier.size(22.dp), tint = Ink) }
            }
        }
    }
}
