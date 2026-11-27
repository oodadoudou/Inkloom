package app.inkloom.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPopupGeometryTest {
    // One pixel per dp keeps the numbers readable; gap 4 dp and margin 8 dp as the pop-up uses.
    private val gap = 4
    private val margin = 8
    private val minimum = IntSize(240, 240)
    private val tablet = IntRect(0, 0, 1280, 800)
    private val railBrush = IntRect(4, 120, 36, 152)
    private val saved = IntSize(600, 520)

    private fun layout(anchor: IntRect, visible: IntRect, side: BrushPopupSide, wanted: IntSize = saved,
                       direction: LayoutDirection = LayoutDirection.Ltr): Pair<IntOffset, IntSize> {
        val size = BrushPopupGeometry.size(wanted, anchor, visible, side, gap, margin, minimum)
        return BrushPopupGeometry.position(anchor, visible, size, side, direction, gap, margin) to size
    }

    private fun assertInside(visible: IntRect, offset: IntOffset, size: IntSize) {
        assertTrue("left $offset", offset.x >= visible.left + margin)
        assertTrue("top $offset", offset.y >= visible.top + margin)
        assertTrue("right ${offset.x + size.width} of ${visible.right}", offset.x + size.width <= visible.right - margin)
        assertTrue("bottom ${offset.y + size.height} of ${visible.bottom}", offset.y + size.height <= visible.bottom - margin)
    }

    @Test fun opensBesideTheLeftRailWithItsNearEdgeWithinEightDp() {
        val (offset, size) = layout(railBrush, tablet, BrushPopupSide.BESIDE)
        assertEquals(saved, size)
        assertTrue("near edge ${offset.x - railBrush.right} px from the button", offset.x - railBrush.right in 0..8)
        assertEquals("top level with the button", railBrush.top, offset.y)
        assertInside(tablet, offset, size)
    }

    @Test fun aRailOnTheRightOpensTowardsTheCanvas() {
        val anchor = IntRect(1244, 120, 1276, 152)
        val (offset, size) = layout(anchor, tablet, BrushPopupSide.BESIDE)
        assertTrue("near edge ${anchor.left - (offset.x + size.width)} px", anchor.left - (offset.x + size.width) in 0..8)
        assertTrue(BrushPopupGeometry.grip(offset, size, anchor, LayoutDirection.Ltr).left)
    }

    @Test fun aButtonLowOnTheRailKeepsThePopupOnScreen() {
        val anchor = IntRect(4, 740, 36, 772)
        val (offset, size) = layout(anchor, tablet, BrushPopupSide.BESIDE)
        assertInside(tablet, offset, size)
        assertEquals(800 - margin - size.height, offset.y)
    }

    @Test fun theContextBarChipOpensItAbove() {
        val chip = IntRect(500, 720, 640, 756)
        val (offset, size) = layout(chip, tablet, BrushPopupSide.ABOVE_OR_BELOW)
        assertEquals("start edges line up", chip.left, offset.x)
        assertTrue("bottom ${chip.top - (offset.y + size.height)} px above the chip", chip.top - (offset.y + size.height) in 0..8)
        assertInside(tablet, offset, size)
    }

    @Test fun aTopBarOpensItBelow() {
        val button = IntRect(40, 8, 72, 40)
        val (offset, size) = layout(button, tablet, BrushPopupSide.ABOVE_OR_BELOW)
        assertTrue(offset.y - button.bottom in 0..8)
        assertInside(tablet, offset, size)
    }

    @Test fun phoneWidthsShrinkItBesideTheRailAndStackThePanes() {
        listOf(320, 375, 430).forEach { width ->
            val phone = IntRect(0, 0, width, 780)
            val (offset, size) = layout(railBrush, phone, BrushPopupSide.BESIDE)
            assertInside(phone, offset, size)
            assertTrue("width $width keeps the near edge by the rail", offset.x - railBrush.right in 0..8)
            assertTrue("width $width: ${size.width} is at least the minimum", size.width >= minimum.width)
            assertTrue(BrushPopupGeometry.stacked(size.width.toFloat()))
        }
        val phone = IntRect(0, 0, 320, 780)
        val chip = IntRect(60, 700, 180, 736)
        val (offset, size) = layout(chip, phone, BrushPopupSide.ABOVE_OR_BELOW)
        assertInside(phone, offset, size)
    }

    @Test fun theKeyboardOrSplitScreenShrinkTheFrameAndThePopupFollows() {
        val withKeyboard = IntRect(0, 0, 1280, 420)
        val (offset, size) = layout(railBrush, withKeyboard, BrushPopupSide.BESIDE)
        assertEquals(420 - 2 * margin, size.height)
        assertInside(withKeyboard, offset, size)
        val lowerHalf = IntRect(0, 400, 1280, 800)
        val anchor = IntRect(4, 420, 36, 452)
        val (lowOffset, lowSize) = layout(anchor, lowerHalf, BrushPopupSide.BESIDE)
        assertInside(lowerHalf, lowOffset, lowSize)
    }

    @Test fun aFrameSmallerThanTheMinimumStillFits() {
        val tiny = IntRect(0, 0, 200, 200)
        val (offset, size) = layout(IntRect(4, 20, 36, 52), tiny, BrushPopupSide.BESIDE)
        assertInside(tiny, offset, size)
    }

    @Test fun rightToLeftLinesUpTheEndEdgesAboveTheChip() {
        val chip = IntRect(500, 720, 640, 756)
        val (offset, size) = layout(chip, tablet, BrushPopupSide.ABOVE_OR_BELOW, direction = LayoutDirection.Rtl)
        assertEquals(chip.right, offset.x + size.width)
        assertTrue(BrushPopupGeometry.grip(offset, size, chip, LayoutDirection.Rtl).let { it.left && it.top })
    }

    @Test fun wideStaysSideBySideAndNarrowStacks() {
        assertFalse(BrushPopupGeometry.stacked(600f))
        assertFalse(BrushPopupGeometry.stacked(560f))
        assertTrue(BrushPopupGeometry.stacked(559f))
    }

    @Test fun theDividerKeepsEachPaneUsable() {
        assertEquals(.6f, BrushPopupGeometry.dragSplit(.5f, 60f, 600f, 240f), 1e-4f)
        assertEquals("the settings keep 240 of 600", .6f, BrushPopupGeometry.dragSplit(.5f, 300f, 600f, 240f), 1e-4f)
        assertEquals("the list keeps 240 of 600", .4f, BrushPopupGeometry.dragSplit(.5f, -300f, 600f, 240f), 1e-4f)
        assertEquals("within the saved range on a large pop-up", .75f, BrushPopupGeometry.clampSplit(.95f, 2000f, 240f), 1e-4f)
        assertEquals("too small for both minimums keeps the saved range", .25f, BrushPopupGeometry.clampSplit(.1f, 300f, 240f), 1e-4f)
        assertEquals(.5f, BrushPopupGeometry.clampSplit(Float.NaN, 600f, 240f), 1e-4f)
    }

    @Test fun theCornerGripGrowsThePopupAwayFromItsButton() {
        assertEquals(650f to 560f, BrushPopupGeometry.resized(600f, 520f, 50f, 40f, BrushPopupGrip(left = false, top = false)))
        assertEquals("a grip on the left grows leftwards", 650f to 480f, BrushPopupGeometry.resized(600f, 520f, -50f, -40f, BrushPopupGrip(left = true, top = false)))
        assertEquals("a grip on the top grows upwards", 600f to 560f, BrushPopupGeometry.resized(600f, 520f, 0f, -40f, BrushPopupGrip(left = false, top = true)))
        assertEquals("kept within the saved range", 240f to 240f, BrushPopupGeometry.resized(300f, 300f, -400f, -400f, BrushPopupGrip(false, false)))
        val (offset, size) = layout(railBrush, tablet, BrushPopupSide.BESIDE)
        assertEquals(BrushPopupGrip(left = false, top = false), BrushPopupGeometry.grip(offset, size, railBrush, LayoutDirection.Ltr))
    }
}
