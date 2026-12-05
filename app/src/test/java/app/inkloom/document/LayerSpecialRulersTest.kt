package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LayerSpecialRulersTest {
    private val w = 1000f
    private val h = 800f

    @Test fun onlyOneSpecialRulerSnapsAndToggleMovesTheSnapOnAndRound() {
        val a = SpecialRuler(id = "a", mode = SpecialRulerMode.PARALLEL, snap = true)
        val b = SpecialRuler(id = "b", mode = SpecialRulerMode.CONCENTRIC, snap = false)
        val c = SpecialRuler(id = "c", mode = SpecialRulerMode.RADIAL, snap = false)
        var rulers = mapOf("one" to LayerRulers(specials = listOf(a, b)), "two" to LayerRulers(specials = listOf(c)))
        fun order() = rulers.flatMap { (layer, r) -> r.specials.map { layer to it } }
        fun snapping() = rulers.values.flatMap { it.specials }.filter { it.snap }.map { it.id }
        rulers = rulers + SpecialRulerSnap.next(order(), rulers)
        assertEquals(listOf("b"), snapping())
        rulers = rulers + SpecialRulerSnap.next(order(), rulers)
        assertEquals("the snap crosses to another layer's ruler", listOf("c"), snapping())
        rulers = rulers + SpecialRulerSnap.next(order(), rulers)
        assertEquals("after the last it goes back to the first", listOf("a"), snapping())
    }

    @Test fun theRotationHandleTurnsTheRulerAndStrokesFollowTheNewAngle() {
        val ruler = SpecialRuler.create(SpecialRulerMode.PARALLEL)
        val state = ruler.state(editing = true)
        val handle = SpecialRulerTransforms.rotationHandle(state, w, h, 72f)
        assertEquals(SpecialRulerHandle.ROTATION, SpecialRulerTransforms.hit(state, handle.x, handle.y, w, h, 1f, 10f, 72f))
        // Drag the handle straight below the centre: the ruler turns to 90°.
        val turned = ruler.placed(SpecialRulerTransforms.move(state, SpecialRulerHandle.ROTATION, .5f * w, .5f * h + 100f, w, h, 1f))
        assertEquals(90f, turned.angleDegrees, .01f)
        val constraint = SpecialRulers.constraintAt(turned.state(), .3f, .3f, .32f, .4f, w, h)!!
        val end = constraint.apply(.4f, .6f)
        assertEquals("a vertical ruler keeps the stroke's x", .3f, end.x, .001f)
    }

    @Test fun theScaleHandleSetsTheGapAndScalesACurve() {
        val concentric = SpecialRuler.create(SpecialRulerMode.CONCENTRIC).state(editing = true)
        val unit = .5f
        val wider = SpecialRulerTransforms.move(concentric, SpecialRulerHandle.SCALE, .5f * w, .5f * h + 200f, w, h, unit)
        assertEquals("two gaps out from the centre", 200f, wider.spacing, .01f)
        val curve = SpecialRuler.create(SpecialRulerMode.PARALLEL_CURVE).state(editing = true)
        val handle = SpecialRulerTransforms.scaleHandle(curve, w, h, 1f)
        val double = SpecialRulerTransforms.move(curve, SpecialRulerHandle.SCALE,
            curve.centerX * w + (handle.x - curve.centerX * w) * 2f, curve.centerY * h + (handle.y - curve.centerY * h) * 2f, w, h, 1f)
        val before = abs(curve.curve[2].x - curve.curve[0].x) * w
        val after = abs(double.curve[2].x - double.curve[0].x) * w
        assertEquals(2f * before, after, 1f)
    }

    @Test fun specialRulersMoveWithTheirLayerAndSaveWithIt() {
        val ruler = SpecialRuler(mode = SpecialRulerMode.PARALLEL, centerX = .25f, centerY = .5f, angleDegrees = 0f)
        val turned = RulerGeometry.rotatedClockwise(LayerRulers(specials = listOf(ruler))).specials.single()
        assertEquals(.5f, turned.centerX, 1e-4f)
        assertEquals(.25f, turned.centerY, 1e-4f)
        assertEquals("a quarter turn turns its lines too", 90f, abs(turned.angleDegrees), .5f)
        val json = Json { ignoreUnknownKeys = true }
        val rulers = LayerRulers(specials = listOf(ruler, SpecialRuler.create(SpecialRulerMode.RADIAL_CURVE).copy(snap = false)))
        assertEquals(rulers, json.decodeFromString(LayerRulers.serializer(), json.encodeToString(LayerRulers.serializer(), rulers)))
        assertTrue(json.decodeFromString(LayerRulers.serializer(), """{"shapes":[]}""").specials.isEmpty())
    }

    @Test fun anOldDocumentsSpecialRulerAndPerspectiveGuideBecomeLayerRulersOnce() {
        val guide = LayerDrawingGuide(specialRulerMode = "CONCENTRIC", specialRulerCenterX = .3f, specialRulerCenterY = .6f, specialRulerSpacing = 90f,
            perspectiveMode = "TWO_POINT", perspectivePoint1X = .1f, perspectivePoint1Y = .4f, perspectivePoint2X = .9f, perspectivePoint2Y = .4f)
        val document = InkDocument(title = "old", pages = listOf(InkPage(layers = listOf(InkLayer(id = "ink", name = "Ink", drawingAssist = true, drawingGuide = guide)))))
        val migrated = LegacyRulerMigration.document(document)
        val layer = migrated.pages.single().layers.single()
        val special = layer.rulers!!.specials.single()
        assertEquals(SpecialRulerMode.CONCENTRIC, special.mode)
        assertEquals(.3f, special.centerX, 1e-4f)
        assertEquals(90f, special.spacing, 1e-4f)
        assertTrue(special.snap)
        assertEquals(listOf(.1f, .4f, .9f, .4f), layer.rulers!!.perspective!!.vanishingPoints)
        assertEquals("NONE", layer.drawingGuide!!.specialRulerMode)
        assertEquals("NONE", layer.drawingGuide!!.perspectiveMode)
        assertEquals("a second load changes nothing", migrated, LegacyRulerMigration.document(migrated))
    }

    @Test fun anAppWideRulerJoinsALayerWithoutTakingTheSnapOrItsPerspectiveRuler() {
        val own = LayerRulers(specials = listOf(SpecialRuler(mode = SpecialRulerMode.PARALLEL)), perspective = PerspectiveRuler.create(1))
        val moved = LegacyRulerMigration.moved(own, SpecialRulerState(mode = SpecialRulerMode.RADIAL), PerspectiveGuideState.defaultFor(PerspectiveGuideMode.TWO_POINT))!!
        assertEquals(2, moved.specials.size)
        assertFalse("the layer's ruler keeps the snap", moved.specials.last().snap)
        assertEquals("the layer's own perspective ruler stays", 1, moved.perspective!!.count)
    }

    @Test fun aParallelRulerTurnsByExactlyOneStepOnAPageThatIsNotSquare() {
        val rulers = LayerRulers(specials = listOf(SpecialRuler(mode = SpecialRulerMode.PARALLEL, angleDegrees = 45f)))

        val turned = RulerNudge.stepped(rulers, RulerNudge.Step.CLOCKWISE, 1000f, 2000f, .5f to .5f)!!

        assertEquals(46f, turned.specials.single().angleDegrees, .01f)
    }

    @Test fun aParallelRulerKeepsItsAngleWhenThePageIsResizedOnOneSide() {
        val rulers = LayerRulers(specials = listOf(SpecialRuler(mode = SpecialRulerMode.PARALLEL, angleDegrees = 45f)))
        // A 1000 × 2000 page made 2000 wide, the art kept at its size on the left.
        val widened = RulerGeometry.mapped(rulers, { x, y -> x / 2f to y }, sourceAspect = .5f, targetAspect = 1f)

        assertEquals(45f, widened.specials.single().angleDegrees, .01f)
    }
}
