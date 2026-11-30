package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2

class PerspectiveRulerEditsTest {
    private val w = 1000f
    private val h = 1000f

    @Test fun twoGuidesMakeAVanishingPointWhereTheyMeetAndParallelOnesOneAtInfinity() {
        val ruler = PerspectiveRulerEdits.addVanishingPoint(null, floatArrayOf(.1f, .1f, .3f, .3f), floatArrayOf(.9f, .1f, .7f, .3f), w, h)!!
        assertEquals(1, ruler.count)
        assertEquals(.5f, ruler.x(0), 1e-4f)
        assertEquals(.5f, ruler.y(0), 1e-4f)
        assertEquals("both guides are kept", 2, ruler.guidesOf(0).size / 2)
        val two = PerspectiveRulerEdits.addVanishingPoint(ruler, floatArrayOf(.1f, .8f, .3f, .8f), floatArrayOf(.1f, .9f, .3f, .9f), w, h)!!
        assertEquals("1-point becomes 2-point", 2, two.count)
        assertTrue("parallel guides give a point at infinity", two.isInfinite(1))
        val three = PerspectiveRulerEdits.addVanishingPoint(two, floatArrayOf(.4f, .9f, .45f, .5f), floatArrayOf(.6f, .9f, .55f, .5f), w, h)!!
        assertEquals(3, three.count)
        assertEquals("a 3-point ruler takes no more", three, PerspectiveRulerEdits.addVanishingPoint(three, floatArrayOf(0f, 0f, 1f, 1f), floatArrayOf(1f, 0f, 0f, 1f), w, h))
        assertEquals(2, PerspectiveRulerEdits.deleteVanishingPoint(three, 0)!!.count)
        assertNull("deleting the last point deletes the ruler", PerspectiveRulerEdits.deleteVanishingPoint(ruler, 0))
    }

    @Test fun aGuideJoinsTheVanishingPointItPointsAtAndCanBeDeleted() {
        val ruler = PerspectiveRuler.create(2)
        // A line from the page's middle towards the right-hand point.
        val added = PerspectiveRulerEdits.addGuide(ruler, .6f, .8f, .8f, .65f, w, h)
        assertEquals(ruler.guidesOf(1).size + 2, added.guidesOf(1).size)
        assertEquals(ruler.guidesOf(0), added.guidesOf(0))
        val last = added.guidesOf(1).size / 2 - 1
        val line = PerspectiveRulerEdits.guideLine(added, 1, last, w, h)
        val hit = PerspectiveRulerEdits.hit(added, (line[0] + line[2]) / 2f, (line[1] + line[3]) / 2f, w, h, 6f)
        assertEquals(PerspectiveHit(1, last), hit)
        assertEquals(ruler.guidesOf(1), PerspectiveRulerEdits.deleteGuide(added, 1, last).guidesOf(1))
    }

    @Test fun anInfinitizedPointSnapsStrokesParallel() {
        val ruler = PerspectiveRulerEdits.infinitize(PerspectiveRuler(listOf(1.5f, .5f)), 0, w, h)
        assertTrue(ruler.isInfinite(0))
        val constraint = PerspectiveGuides.constraintAt(ruler.asGuide(), .2f, .3f, .3f, .31f, w, h)!!
        val end = constraint.apply(.7f, .4f)
        assertEquals("the stroke runs level, towards the far point's direction", .3f, end.y, 1e-3f)
        assertFalse("it cannot be dragged", ruler.moved(0, .2f, .2f) != ruler)
    }

    @Test fun fixedPointsStayAndFixEyeLevelKeepsPointsOnTheEyeLevel() {
        val fixed = PerspectiveRulerEdits.toggleFixed(PerspectiveRuler.create(2), 0)
        assertEquals(fixed, fixed.moved(0, .3f, .3f))
        assertFalse(PerspectiveRulerEdits.toggleFixed(fixed, 0).fixed[0])
        val level = PerspectiveRuler.create(2).copy(fixEyeLevel = true).moved(1, .9f, .1f)
        assertEquals("the point slid along the eye level", .42f, level.y(1), 1e-4f)
        assertEquals(.9f, level.x(1), 1e-4f)
    }

    @Test fun horizontalizeLevelsATiltedEyeLevel() {
        val tilted = PerspectiveRuler(listOf(.1f, .3f, .9f, .5f, .5f, -.5f))
        val level = PerspectiveRulerEdits.horizontalized(tilted, w, h)
        assertEquals(level.y(0), level.y(1), 1e-4f)
        val before = hypot(tilted.x(1) - tilted.x(0), tilted.y(1) - tilted.y(0))
        assertEquals("the points keep their distance", before, hypot(level.x(1) - level.x(0), level.y(1) - level.y(0)), 1e-4f)
        // The third point turned with the rest: it stays perpendicular-ish above the eye level's middle.
        val angle = Math.toDegrees(atan2((level.y(2) - .4f).toDouble(), (level.x(2) - .5f).toDouble()))
        assertTrue(abs(angle + 90.0) < 20.0)
    }

    @Test fun onlyPointsWithGuidesSnapWhenAsked() {
        val ruler = PerspectiveRuler.create(2).let { it.copy(guides = listOf(it.guidesOf(0), emptyList())) }
        assertEquals(PerspectiveGuideMode.TWO_POINT, ruler.asGuide().mode)
        assertEquals(PerspectiveGuideMode.ONE_POINT, ruler.copy(snapOnlyWithGuides = true).asGuide().mode)
    }

    @Test fun groundGridLinesRunToTheVanishingPointsAndGridSizeSpacesThem() {
        val ruler = PerspectiveRuler.create(2).copy(gridPlanes = setOf(PerspectiveGridPlane.XZ), gridSize = .05f)
        val lines = PerspectiveRulerEdits.gridLines(ruler, PerspectiveGridPlane.XZ, w, h)
        assertTrue(lines.isNotEmpty())
        val first = (0 until lines.size / 4).filter { lines[it * 4] == ruler.x(0) * w && lines[it * 4 + 1] == ruler.y(0) * h }
        assertTrue("lines start at the left point", first.size > 10)
        val coarse = PerspectiveRulerEdits.gridLines(ruler.copy(gridSize = .1f), PerspectiveGridPlane.XZ, w, h)
        assertEquals("same count, wider apart", lines.size, coarse.size)
        assertTrue(lines.toList() != coarse.toList())
        assertEquals("an old ground grid switch shows the XZ plane", setOf(PerspectiveGridPlane.XZ), PerspectiveRuler.create(1).copy(grid = true).planes)
    }

    @Test fun oldPerspectiveRulersLoadAndNewFieldsSave() {
        val json = Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString(PerspectiveRuler.serializer(), """{"vanishingPoints":[0.2,0.4,0.8,0.4],"grid":true}""")
        assertEquals(2, old.count)
        assertTrue(old.guidesOf(0).isEmpty())
        val ruler = PerspectiveRulerEdits.infinitize(PerspectiveRuler.create(3), 2, w, h).copy(fixEyeLevel = true, gridPlanes = setOf(PerspectiveGridPlane.XY), snapOnlyWithGuides = true)
        assertEquals(ruler, json.decodeFromString(PerspectiveRuler.serializer(), json.encodeToString(PerspectiveRuler.serializer(), ruler)))
    }

    private fun hypot(x: Float, y: Float) = kotlin.math.hypot(x * w, y * h) / w
}
