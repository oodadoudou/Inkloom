package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressureCurveEditingTest {
    private val diagonal = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(1f, 1f))
    private val soft = EditorCurves.controlPoints(PressureCurveShape.SOFT)

    @Test fun linearIsEditedAsItsEndsAndStoredEmpty() {
        assertEquals(diagonal, PressureCurveEditing.editable(emptyList()))
        assertEquals(soft, PressureCurveEditing.editable(soft))
        assertEquals(emptyList<BrushCurvePoint>(), PressureCurveEditing.stored(diagonal))
        assertEquals(soft, PressureCurveEditing.stored(soft))
        assertEquals(PressureCurveShape.LINEAR, EditorCurves.shapeOf(PressureCurveEditing.stored(diagonal)))
    }

    @Test fun aDownNearAPointGrabsIt() {
        val drag = requireNotNull(PressureCurveEditing.startDrag(soft, .52f, .7f, .1f))
        assertEquals(soft, drag.base)
        assertEquals(1, drag.index)
        assertEquals(0, PressureCurveEditing.pointNear(soft, .02f, .03f, .1f))
        assertNull(PressureCurveEditing.pointNear(soft, .25f, .9f, .1f))
    }

    @Test fun aDownOnEmptySpaceAddsAPointInOrder() {
        val drag = requireNotNull(PressureCurveEditing.startDrag(emptyList(), .4f, .8f, .05f))
        assertEquals(listOf(0f, .4f, 1f), drag.base.map { it.x })
        assertEquals(1, drag.index)
        assertEquals(.8f, drag.base[1].y, 0f)
        val edge = requireNotNull(PressureCurveEditing.startDrag(emptyList(), -.2f, 1.4f, .05f))
        assertTrue("an added point stays strictly inside", edge.base[edge.index].x in .001f..(.999f))
        assertEquals(1f, edge.base[edge.index].y, 0f)
    }

    @Test fun aFullCurveAddsNothing() {
        val full = (0 until PressureCurveEditing.MAX_POINTS).map { BrushCurvePoint(it / 11f, it / 11f) }
        assertNull(PressureCurveEditing.startDrag(full, .05f, .9f, .01f))
        assertNotNull(PressureCurveEditing.startDrag(full, 0f, 0f, .01f))
    }

    @Test fun moveKeepsEndsOnTheirEdgesAndInnerPointsBetweenNeighbours() {
        val curve = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(.3f, .2f), BrushCurvePoint(.6f, .7f), BrushCurvePoint(1f, 1f))
        assertEquals(BrushCurvePoint(0f, .4f), PressureCurveEditing.move(curve, 0, .5f, .4f)[0])
        assertEquals(BrushCurvePoint(1f, 0f), PressureCurveEditing.move(curve, 3, .2f, -1f)[3])
        assertEquals(BrushCurvePoint(.6f, 1f), PressureCurveEditing.move(curve, 1, .9f, 2f)[1])
        assertEquals(BrushCurvePoint(.3f, .5f), PressureCurveEditing.move(curve, 2, .1f, .5f)[2])
        assertEquals(curve, PressureCurveEditing.move(curve, 9, .5f, .5f))
        assertEquals("the source list is untouched", .2f, curve[1].y, 0f)
    }

    @Test fun unsortedImportedCurvesNeverInvertTheClamp() {
        val unsorted = listOf(BrushCurvePoint(0f, 0f), BrushCurvePoint(.7f, .3f), BrushCurvePoint(.4f, .6f), BrushCurvePoint(1f, 1f))
        assertEquals(.4f, PressureCurveEditing.move(unsorted, 1, .9f, .5f)[1].x, 0f)
        assertEquals(.7f, PressureCurveEditing.move(unsorted, 2, .1f, .5f)[2].x, 0f)
    }

    @Test fun draggingAnInnerPointOffTheGraphRemovesItAndBackRestoresIt() {
        val drag = CurveDrag(soft, 1)
        assertEquals(listOf(soft[0], soft[2]), drag.at(.5f, 1.3f))
        assertEquals(listOf(soft[0], soft[2]), drag.at(-.3f, .5f))
        assertEquals(3, drag.at(.5f, 1.05f).size)
        assertEquals(BrushCurvePoint(.5f, .9f), drag.at(.5f, .9f)[1])
    }

    @Test fun endPointsAreNeverRemoved() {
        val end = CurveDrag(soft, 2)
        assertEquals(3, end.at(.5f, 2f).size)
        assertEquals(1f, end.at(.5f, 2f)[2].x, 0f)
        assertEquals(soft, PressureCurveEditing.remove(soft, 0))
        assertEquals(soft, PressureCurveEditing.remove(soft, 2))
        assertEquals(2, PressureCurveEditing.remove(soft, 1).size)
    }
}
