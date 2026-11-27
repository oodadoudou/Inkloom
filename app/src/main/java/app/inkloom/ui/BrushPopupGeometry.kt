package app.inkloom.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.inkloom.settings.BrushPopupSettings

/** Which way the brush pop-up opens from the button that opened it. */
internal enum class BrushPopupSide {
    /** Beside a button of a vertical tool rail: to its right, or to its left near the right edge. */
    BESIDE,
    /** Above or below a button of a horizontal bar: above when there is room. */
    ABOVE_OR_BELOW,
}

/**
 * Where the brush pop-up goes and how big it is, all in pixels. [gap] is the space kept from the
 * anchor (the near edge stays within it), [margin] the space kept from the visible frame's edges.
 */
internal object BrushPopupGeometry {
    /** Narrower than this, the list sits above the settings instead of beside them. */
    const val STACK_BELOW_DP = 560f
    /** The least each pane keeps when the divider is dragged: wide (beside) and stacked (above). */
    const val MIN_PANE_WIDTH_DP = 240f
    const val MIN_PANE_HEIGHT_DP = 140f

    /** The saved size trimmed to the room on the anchor's roomier side, never below [minimum] where the frame allows it. */
    fun size(saved: IntSize, anchor: IntRect, visible: IntRect, side: BrushPopupSide, gap: Int, margin: Int, minimum: IntSize): IntSize {
        val frameWidth = (visible.width - 2 * margin).coerceAtLeast(1)
        val frameHeight = (visible.height - 2 * margin).coerceAtLeast(1)
        return when (side) {
            BrushPopupSide.BESIDE -> {
                val room = maxOf(visible.right - margin - anchor.right - gap, anchor.left - gap - visible.left - margin)
                IntSize(fit(saved.width, room, minimum.width, frameWidth), fit(saved.height, frameHeight, minimum.height, frameHeight))
            }
            BrushPopupSide.ABOVE_OR_BELOW -> {
                val room = maxOf(anchor.top - gap - visible.top - margin, visible.bottom - margin - anchor.bottom - gap)
                IntSize(fit(saved.width, frameWidth, minimum.width, frameWidth), fit(saved.height, room, minimum.height, frameHeight))
            }
        }
    }

    /** [wanted], at most [room], at least [minimum] (but never more than the frame's [limit]). */
    private fun fit(wanted: Int, room: Int, minimum: Int, limit: Int): Int =
        wanted.coerceAtMost(room).coerceAtLeast(minOf(minimum, limit)).coerceAtMost(limit)

    /** The pop-up's top-left: next to [anchor] on the side with room, and always inside [visible]. */
    fun position(anchor: IntRect, visible: IntRect, popup: IntSize, side: BrushPopupSide, layoutDirection: LayoutDirection, gap: Int, margin: Int): IntOffset {
        val minX = visible.left + margin
        val maxX = (visible.right - margin - popup.width).coerceAtLeast(minX)
        val minY = visible.top + margin
        val maxY = (visible.bottom - margin - popup.height).coerceAtLeast(minY)
        return when (side) {
            BrushPopupSide.BESIDE -> {
                val after = anchor.right + gap
                val before = anchor.left - gap - popup.width
                val towardsCentre = anchor.center.x <= visible.center.x
                val x = when {
                    towardsCentre && after <= maxX -> after
                    !towardsCentre && before >= minX -> before
                    after <= maxX -> after
                    before >= minX -> before
                    else -> if (visible.right - anchor.right >= anchor.left - visible.left) after else before
                }
                IntOffset(x.coerceIn(minX, maxX), anchor.top.coerceIn(minY, maxY))
            }
            BrushPopupSide.ABOVE_OR_BELOW -> {
                val above = anchor.top - gap - popup.height
                val below = anchor.bottom + gap
                val y = when {
                    above >= minY -> above
                    below <= maxY -> below
                    else -> if (anchor.top - visible.top >= visible.bottom - anchor.bottom) above else below
                }
                val x = if (layoutDirection == LayoutDirection.Ltr) anchor.left else anchor.right - popup.width
                IntOffset(x.coerceIn(minX, maxX), y.coerceIn(minY, maxY))
            }
        }
    }

    /** Whether a pop-up [widthDp] wide stacks the list above the settings. */
    fun stacked(widthDp: Float): Boolean = widthDp < STACK_BELOW_DP

    /** The list's share after the divider moved [deltaPx] along a pop-up [extentPx] long, each pane keeping [minPanePx]. */
    fun dragSplit(split: Float, deltaPx: Float, extentPx: Float, minPanePx: Float): Float =
        clampSplit(split + if (extentPx > 0f) deltaPx / extentPx else 0f, extentPx, minPanePx)

    /** [split] within the saved range and leaving each pane at least [minPanePx] of [extentPx] where there is room. */
    fun clampSplit(split: Float, extentPx: Float, minPanePx: Float): Float {
        val range = BrushPopupSettings.splitRange
        val ranged = BrushPopupSettings.split(split)
        if (extentPx <= 0f || minPanePx * 2f > extentPx) return ranged.coerceIn(range)
        val least = maxOf(range.start, minPanePx / extentPx)
        val most = minOf(range.endInclusive, 1f - minPanePx / extentPx)
        return if (least > most) .5f else ranged.coerceIn(least, most)
    }

    /**
     * A size after its corner grip moved ([dxDp], [dyDp]), kept within the saved ranges. The grip sits
     * on the corner away from the button: [grip] says which way that corner faces.
     */
    fun resized(widthDp: Float, heightDp: Float, dxDp: Float, dyDp: Float, grip: BrushPopupGrip): Pair<Float, Float> {
        val dx = if (grip.left) -dxDp else dxDp
        val dy = if (grip.top) -dyDp else dyDp
        return BrushPopupSettings.width(widthDp + dx) to BrushPopupSettings.height(heightDp + dy)
    }

    /** The corner away from [anchor] for a pop-up at [offset]: where it grows from. */
    fun grip(offset: IntOffset, popup: IntSize, anchor: IntRect, layoutDirection: LayoutDirection): BrushPopupGrip {
        val left = offset.x + popup.width <= anchor.left || (layoutDirection == LayoutDirection.Rtl && offset.x < anchor.left)
        return BrushPopupGrip(left = left, top = offset.y + popup.height <= anchor.top)
    }
}

/** A corner of the pop-up, by the sides it touches. */
internal data class BrushPopupGrip(val left: Boolean, val top: Boolean)
