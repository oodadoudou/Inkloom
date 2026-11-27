package app.inkloom.ui

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class PointerExclusionTest {
    @Test fun nothingExcludedPassesThrough() {
        assertEquals(PointerExclusion.Pass, PointerExclusion.resolve(MotionEvent.ACTION_MOVE, 0, 2, emptySet()))
        assertEquals(PointerExclusion.Pass, PointerExclusion.resolve(MotionEvent.ACTION_UP, 0, 1, emptySet()))
    }

    @Test fun aContactOnTheKeyAloneNeverReachesTheCanvas() {
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL).forEach {
            assertEquals(PointerExclusion.Drop, PointerExclusion.resolve(it, 0, 1, setOf(0)))
        }
    }

    @Test fun thePenJoiningAHeldKeyStartsItsOwnStream() {
        assertEquals(PointerExclusion.Rewrite(MotionEvent.ACTION_DOWN, 0, listOf(1)),
            PointerExclusion.resolve(MotionEvent.ACTION_POINTER_DOWN, 1, 2, setOf(0)))
        assertEquals(PointerExclusion.Rewrite(MotionEvent.ACTION_MOVE, 0, listOf(1)),
            PointerExclusion.resolve(MotionEvent.ACTION_MOVE, 0, 2, setOf(0)))
        assertEquals(PointerExclusion.Rewrite(MotionEvent.ACTION_UP, 0, listOf(1)),
            PointerExclusion.resolve(MotionEvent.ACTION_POINTER_UP, 1, 2, setOf(0)))
    }

    @Test fun theKeyLandingOrLiftingDuringAStrokeIsInvisible() {
        assertEquals(PointerExclusion.Drop, PointerExclusion.resolve(MotionEvent.ACTION_POINTER_DOWN, 1, 2, setOf(1)))
        assertEquals(PointerExclusion.Drop, PointerExclusion.resolve(MotionEvent.ACTION_POINTER_UP, 1, 2, setOf(1)))
        assertEquals(PointerExclusion.Rewrite(MotionEvent.ACTION_MOVE, 0, listOf(0)),
            PointerExclusion.resolve(MotionEvent.ACTION_MOVE, 0, 2, setOf(1)))
    }

    @Test fun otherPointersKeepTheirTransitionsWithShiftedIndices() {
        val plan = PointerExclusion.resolve(MotionEvent.ACTION_POINTER_DOWN, 2, 3, setOf(0)) as PointerExclusion.Rewrite
        assertEquals(PointerExclusion.Rewrite(MotionEvent.ACTION_POINTER_DOWN, 1, listOf(1, 2)), plan)
        assertEquals(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), plan.action)
        assertEquals(PointerExclusion.Rewrite(MotionEvent.ACTION_CANCEL, 0, listOf(1, 2)),
            PointerExclusion.resolve(MotionEvent.ACTION_CANCEL, 0, 3, setOf(0)))
    }
}
