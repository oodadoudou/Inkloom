package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class ObjectAlignmentTest {
    private val boxes = listOf(SnapBox(.1f, .1f, .2f, .2f), SnapBox(.3f, .4f, .5f, .5f), SnapBox(.8f, .2f, .9f, .3f))

    @Test
    fun alignRightToTheCanvasPutsEveryRightEdgeOnTheCanvasEdge() {
        val moved = boxes.zip(ObjectAlignment.offsets(boxes, AlignOperation.ALIGN_RIGHT, SnapBox(0f, 0f, 1f, 1f))).map { (b, o) -> b.right + o.first }
        moved.forEach { assertEquals(1f, it, 1e-5f) }
    }

    @Test
    fun distributeHorizontalSpacingLeavesEqualGapsAndKeepsTheOuterObjects() {
        val offsets = ObjectAlignment.offsets(boxes, AlignOperation.SPACE_X, SnapBox(0f, 0f, 1f, 1f))
        val moved = boxes.zip(offsets).map { (b, o) -> b.moved(o.first, o.second) }
        assertEquals(.1f, moved[0].left, 1e-5f); assertEquals(.9f, moved[2].right, 1e-5f)
        assertEquals(moved[1].left - moved[0].right, moved[2].left - moved[1].right, 1e-5f)
    }

    @Test
    fun autoAlignsToTheSelectionAreaWhenThereIsOne() {
        assertEquals(AlignReference.SELECTION, ObjectAlignment.resolved(AlignReference.AUTO, 3, hasSelection = true, hasGuide = false))
        assertEquals(AlignReference.CANVAS, ObjectAlignment.resolved(AlignReference.AUTO, 1, hasSelection = false, hasGuide = false))
    }
}
