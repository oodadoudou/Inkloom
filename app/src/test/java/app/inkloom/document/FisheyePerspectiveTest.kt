package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class FisheyePerspectiveTest {
    private val w = 1000f
    private val h = 800f

    @Test fun theLensRoundTripsAndKeepsItsCentre() {
        val lens = FisheyeLens(500f, 400f, .7f, w, h)
        assertEquals(500f to 400f, lens.distort(500f, 400f))
        listOf(120f to 80f, 900f to 700f, 510f to 300f, -200f to 400f).forEach { (x, y) ->
            val (ux, uy) = lens.undistort(x, y)
            val (dx, dy) = lens.distort(ux, uy)
            assertEquals(x, dx, .05f); assertEquals(y, dy, .05f)
        }
        val (far, _) = lens.undistort(950f, 400f)
        assertTrue("points away from the centre spread out behind the lens", far > 950f)
        assertTrue("infinity lies on the lens edge", lens.distort(1e9f, 400f).first - 500f <= lens.horizonRadius + .5f)
    }

    @Test fun guidesThroughTheCentreStayStraightAndOthersBend() {
        val lens = FisheyeLens(500f, 400f, 1f, w, h)
        val straight = lens.ray(500f, 400f, 900f, 400f)
        for (i in 0 until straight.size / 2) assertEquals(400f, straight[i * 2 + 1], 1e-2f)
        // A level line above the centre bows away from it, towards the top of the page, at its ends.
        val bent = lens.rayAlong(500f, 150f, 1f, 0f)
        assertTrue(bent.last() > 150f + 20f)
    }

    @Test fun snappingFollowsTheArcTowardsTheVanishingPoint() {
        val ruler = PerspectiveRuler.createFisheye(3, .8f).copy(vanishingPoints = listOf(.9f, .25f, .1f, .9f, .5f, .02f))
        val constraint = FisheyePerspective.constraintAt(ruler, .15f, .2f, .19f, .205f, w, h)!!
        val lens = FisheyeLens.of(ruler, w, h)
        val (sx, sy) = lens.undistort(150f, 160f)
        val (vx, vy) = lens.undistort(900f, 200f)
        // Every snapped point lies, behind the lens, on the straight line from the start to the vanishing point.
        listOf(.4f to .3f, .6f to .1f, .8f to .26f).forEach { (x, y) ->
            val p = constraint.apply(x, y)
            val (ux, uy) = lens.undistort(p.x * w, p.y * h)
            val cross = (vx - sx) * (uy - sy) - (vy - sy) * (ux - sx)
            assertEquals(0f, cross / hypot(vx - sx, vy - sy), .5f)
        }
        // And on screen the guide is an arc bowing away from the lens centre, not the straight chord.
        val mid = constraint.apply(.55f, .22f)
        val chordY = .2f + .05f * (mid.x - .15f) / .75f
        assertTrue("${mid.y} vs $chordY", (chordY - mid.y) * h > 10f)
    }

    @Test fun onePointFisheyeOffersLevelAndUprightArcs() {
        val ruler = PerspectiveRuler.createFisheye(1, .6f)
        val level = FisheyePerspective.constraintAt(ruler, .5f, .5f, .6f, .5f, w, h)!!
        assertEquals(.5f, level.apply(.8f, .52f).y, 1e-3f)
        val upright = FisheyePerspective.constraintAt(ruler, .2f, .5f, .2f, .6f, w, h)!!
        val p = upright.apply(.2f, .1f)
        assertTrue("the upright off-centre line bends inwards towards the top", p.x > .2f)
    }

    @Test fun noFisheyeOrNoSnapOrTooLittleMovementGivesNoConstraint() {
        assertNull(FisheyePerspective.constraintAt(PerspectiveRuler.create(2), .5f, .5f, .6f, .5f, w, h))
        val fisheye = PerspectiveRuler.createFisheye(2)
        assertNull(FisheyePerspective.constraintAt(fisheye.copy(snap = listOf(false, false)), .5f, .5f, .6f, .5f, w, h))
        assertNull(FisheyePerspective.constraintAt(fisheye, .5f, .5f, .5001f, .5f, w, h, minimumMovementPixels = 3f))
    }

    @Test fun theLensCentreMovesWithTheRulersAndIsSaved() {
        val ruler = PerspectiveRuler.createFisheye(2, .4f).movedCenter(.3f, .6f)
        val flipped = RulerGeometry.flipped(LayerRulers(perspective = ruler), CanvasFlip.HORIZONTAL).perspective!!
        assertEquals(.7f, flipped.centerX, 1e-5f); assertEquals(.6f, flipped.centerY, 1e-5f)
        assertEquals(1f, ruler.withFisheye(4f).fisheye); assertEquals(0f, ruler.withFisheye(Float.NaN).fisheye)
        val document = InkDocument(id = "doc", title = "Doc", pages = listOf(InkPage(layers = defaultInkLayers() +
            InkLayer(name = "Ruler", rulers = LayerRulers(perspective = ruler)))))
        val restored = DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(document))
        assertEquals(ruler, restored.pages.single().layers.last().rulers?.perspective)
    }

    @Test fun rulersSavedBeforeFisheyeReadAsStraight() {
        val legacy = """{"vanishingPoints":[0.5,0.42],"snap":[true],"fixed":[false],"grid":false}"""
        val ruler = kotlinx.serialization.json.Json.decodeFromString(PerspectiveRuler.serializer(), legacy)
        assertEquals(0f, ruler.fisheye); assertEquals(.5f, ruler.centerX)
    }
}
