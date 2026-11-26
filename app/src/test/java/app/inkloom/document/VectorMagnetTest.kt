package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.assertNear
import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorMagnetTest {
    private val wall = dense(100f, 10f, 100f, 90f)

    @Test fun anEndShortOfALineSnapsOntoIt() {
        val drawn = dense(20f, 50f, 94f, 50f)
        val snapped = VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 10f, wholeLine = false)
        val last = snapped.pointCount - 1
        assertNear(100f, px(snapped, last), .01f, "the end lands on the line")
        assertNear(50f, py(snapped, last), .01f)
        assertNear(20f, px(snapped, 0), .01f, "the far end stays")
        assertNear(50f, py(snapped, 0), .01f)
    }

    @Test fun lineEndsWinOverTheLineBody() {
        val drawn = dense(20f, 15f, 96f, 15f)
        val snapped = VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 8f, wholeLine = false)
        val last = snapped.pointCount - 1
        assertNear(100f, px(snapped, last), .01f)
        assertNear(10f, py(snapped, last), .01f, "pulled to the other line's end, not straight across")
    }

    @Test fun nothingInReachLeavesTheSameLine() {
        val drawn = dense(20f, 50f, 70f, 50f)
        assertSame(drawn, VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 10f, wholeLine = false))
        assertSame(drawn, VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 0f, wholeLine = true))
    }

    @Test fun theSnapEasesInRatherThanKinking() {
        val drawn = dense(20f, 50f, 94f, 50f, step = 2f)
        val snapped = VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 10f, wholeLine = false)
        for (i in 1 until snapped.pointCount) {
            assertTrue("x keeps increasing", px(snapped, i) >= px(snapped, i - 1) - 1e-3f)
        }
        assertNear(56f, px(snapped, (snapped.pointCount - 1) / 2), .5f, "the middle barely moves")
    }

    @Test fun aLongLineClosesOntoItsOwnStart() {
        val loop = VectorEditFixtures.line(20f, 20f, 80f, 20f, 80f, 80f, 20f, 80f, 24f, 26f)
        val snapped = VectorMagnet.snap(loop, VectorLayerContent(), frame, reach = 10f, wholeLine = false)
        val last = snapped.pointCount - 1
        assertNear(20f, px(snapped, last), .01f)
        assertNear(20f, py(snapped, last), .01f)
    }

    @Test fun wholeLinePullsTheBodyOntoALineItFollows() {
        val drawn = dense(96f, 30f, 96f, 70f, step = 2f)
        val snapped = VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 10f, wholeLine = true)
        (0 until snapped.pointCount).forEach { assertNear(100f, px(snapped, it), .01f, "point $it lies on the line") }
        val endsOnly = VectorMagnet.snap(drawn, VectorLayerContent(listOf(wall)), frame, reach = 10f, wholeLine = false)
        assertNear(96f, px(endsOnly, endsOnly.pointCount / 2), .01f, "without whole line, the middle stays")
    }

    @Test fun strengthWidensTheReach() {
        assertTrue(VectorMagnet.reachDp(1f) > VectorMagnet.reachDp(0f))
        assertNear(VectorMagnet.reachDp(0f), VectorMagnet.reachDp(-1f), 0f)
    }
}
