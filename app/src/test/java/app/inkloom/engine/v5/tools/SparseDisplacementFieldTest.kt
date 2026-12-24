package app.inkloom.engine.v5.tools

import app.inkloom.document.LiquifyMode
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SparseDisplacementFieldTest {
    @Test fun distortionIsDeterministicBoundedAndDoesNotAffectReconstruct() {
        fun field(distortion: Float) = SparseDisplacementField(512, 512).also {
            it.appendSegment(180f, 256f, 240f, 256f, 80f, .8f, .4f, LiquifyMode.PUSH, distortion)
        }
        val smooth = field(0f)
        val first = field(.8f)
        val second = field(.8f)
        assertEquals(first.displacementAt(230f, 256f), second.displacementAt(230f, 256f))
        assertTrue(first.displacementAt(230f, 256f) != smooth.displacementAt(230f, 256f))
        assertEquals(0f, first.displacementAt(500f, 500f).first, 0f)
        repeat(6) {
            first.appendSegment(230f, 256f, 230f, 256f, 80f, .45f, .3f, LiquifyMode.RECONSTRUCT, .8f)
        }
        assertTrue(hypot(first.displacementAt(230f, 256f).first, first.displacementAt(230f, 256f).second) <
            hypot(second.displacementAt(230f, 256f).first, second.displacementAt(230f, 256f).second))
    }

    @Test fun contactCopyRetainsSparseWarpWithoutMutatingCommittedField() {
        val field = SparseDisplacementField(8192, 8192)
        field.appendSegment(180f, 256f, 240f, 256f, 80f, 1f, .3f, LiquifyMode.PUSH)
        val before = field.displacementAt(230f, 256f)
        val contact = field.copy()
        assertEquals(field.retainedByteSize, contact.retainedByteSize)
        assertEquals(field.processedStampCount, contact.processedStampCount)
        repeat(6) { contact.appendSegment(230f, 256f, 230f, 256f, 80f, .45f, .3f, LiquifyMode.RECONSTRUCT) }
        assertEquals(before, field.displacementAt(230f, 256f))
        val after = contact.displacementAt(230f, 256f)
        assertTrue(hypot(after.first, after.second) < hypot(before.first, before.second))
        assertTrue(contact.retainedByteSize <= 4L * 64 * 64 * 2 * Float.SIZE_BYTES)
    }

    @Test fun aLongPushCarriesThePictureAlongAllTheWay() {
        for (step in listOf(5f, 30f)) {
            val field = SparseDisplacementField(2048, 1024)
            var x = 300f
            while (x < 900f) {
                field.appendSegment(x, 510f, x + step, 510f, 50f, 1f, .5f, LiquifyMode.PUSH)
                x += step
            }
            val moved = field.displacementAt(300f, 510f).first
            assertTrue("the middle of the brush holds on to its paint over 600 px, moved $moved in steps of $step", moved > 590f)
        }
    }

    @Test fun aStillModesStrokeIsTheSameAtEveryPenAndFrameRate() {
        for (mode in listOf(LiquifyMode.TWIRL_CLOCKWISE, LiquifyMode.PINCH, LiquifyMode.EXPAND, LiquifyMode.CRYSTALS)) {
            fun stroke(events: Int) = SparseDisplacementField(1024, 512).also { field ->
                for (at in 0 until events) {
                    field.appendSegment(200f + 300f * at / events, 256f, 200f + 300f * (at + 1) / events, 256f, 60f, .5f, .3f, mode, seconds = .5f / events)
                }
            }
            fun rest(frames: Int) = SparseDisplacementField(1024, 512).also { field ->
                repeat(frames) { field.appendSegment(300f, 256f, 300f, 256f, 60f, .5f, .3f, mode, seconds = 1f / frames) }
            }
            for ((name, slow, fast) in listOf(Triple("stroke", stroke(15), stroke(120)), Triple("rest", rest(60), rest(120)))) {
                for (y in listOf(226f, 246f, 276f)) {
                    val a = slow.displacementAt(320f, y); val b = fast.displacementAt(320f, y)
                    val apart = hypot(a.first - b.first, a.second - b.second)
                    assertTrue("$mode $name at $y: $a and $b", apart < 1.5f + hypot(a.first, a.second) * .12f)
                }
            }
        }
    }

    @Test fun missingTilesAreIdentityAndOneLocalStrokeStaysSparseOn8kPage() {
        val field = SparseDisplacementField(8192, 8192)
        assertEquals(0f, field.displacementAt(4000f, 4000f).first, 0f)
        assertNotNull(field.appendSegment(120f, 120f, 150f, 125f, 48f, .8f, .5f, LiquifyMode.PUSH))
        assertTrue(field.tileCount in 1..4)
        assertTrue(field.retainedByteSize <= 4L * 64 * 64 * 2 * Float.SIZE_BYTES)
        assertEquals(0f, field.displacementAt(4000f, 4000f).second, 0f)
    }

    @Test fun appendedInputProcessesOnlyTheNewSegmentAndAccumulatesDisplacement() {
        val field = SparseDisplacementField(1024, 1024)
        field.appendSegment(100f, 200f, 140f, 200f, 40f, 1f, .2f, LiquifyMode.PUSH)
        val afterFirst = field.displacementAt(140f, 200f).first
        val firstStampCount = field.processedStampCount
        field.appendSegment(140f, 200f, 144f, 200f, 40f, 1f, .2f, LiquifyMode.PUSH)
        val afterSecond = field.displacementAt(142f, 200f).first
        assertTrue(afterFirst > 0f)
        assertTrue(afterSecond > afterFirst)
        assertEquals("Only the newly appended short segment emits one stamp", firstStampCount + 1, field.processedStampCount)
    }

    @Test fun reconstructReducesTheStoredWarpRatherThanResamplingPixels() {
        val field = SparseDisplacementField(512, 512)
        field.appendSegment(180f, 256f, 240f, 256f, 80f, 1f, .3f, LiquifyMode.PUSH)
        val before = field.displacementAt(230f, 256f)
        repeat(6) {
            field.appendSegment(230f, 256f, 230f, 256f, 80f, .45f, .3f, LiquifyMode.RECONSTRUCT)
        }
        val after = field.displacementAt(230f, 256f)
        assertTrue(hypot(after.first, after.second) < hypot(before.first, before.second))
    }

    @Test fun aHarderBrushPushesFurtherOutAtFullForceAndEveryBrushFadesAtItsRim() {
        fun push(hardness: Float, away: Float): Float {
            val field = SparseDisplacementField(512, 512)
            field.appendSegment(250f, 256f, 256f, 256f, 80f, 1f, hardness, LiquifyMode.PUSH)
            return field.displacementAt(252f, 256f + away).first
        }
        assertTrue("middle: soft ${push(0f, 0f)}, hard ${push(1f, 0f)}", push(0f, 0f) > 5.4f && push(1f, 0f) > 5.4f)
        assertTrue("half way out: soft ${push(0f, 40f)}, hard ${push(1f, 40f)}", push(1f, 40f) > push(0f, 40f) * 2f)
        assertTrue("${push(1f, 60f)}", push(1f, 60f) > 5.4f)
        assertTrue("${push(1f, 78f)}", push(1f, 78f) < 1f)
    }

    @Test fun stationaryProfessionalModesProduceFiniteLocalFields() {
        val modes = listOf(
            LiquifyMode.TWIRL_CLOCKWISE,
            LiquifyMode.TWIRL_COUNTERCLOCKWISE,
            LiquifyMode.PINCH,
            LiquifyMode.EXPAND,
            LiquifyMode.CRYSTALS,
        )
        modes.forEach { mode ->
            val field = SparseDisplacementField(512, 512)
            assertNotNull(field.appendSegment(256f, 256f, 256f, 256f, 96f, .8f, .45f, mode))
            val value = field.displacementAt(300f, 256f)
            assertTrue("$mode x must be finite", value.first.isFinite())
            assertTrue("$mode y must be finite", value.second.isFinite())
            assertTrue("$mode must remain local", field.tileCount <= 4)
        }
    }
}
