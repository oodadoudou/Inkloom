package app.inkloom.document

import androidx.compose.ui.input.key.Key
import app.inkloom.ui.CelMotionKeys
import app.inkloom.ui.KeyframeGraphCurves
import app.inkloom.ui.PlaybackClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationClipsTest {
    /** Folder "f" with cels named as their ids, [cels] as (layer, frames), the first shown. */
    private fun page(vararg cels: Pair<String, Int>): InkPage {
        val ids = cels.map { it.first }.filter { it.isNotEmpty() }.distinct()
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = cels.map { (id, n) -> AnimationCel(id, n) }, current = cels.first().first))
        return InkPage(layers = listOf(folder) + ids.map { InkLayer(id = it, name = it.uppercase(), parentId = "f", visible = it == cels.first().first) })
    }

    private fun InkPage.track(id: String = "f") = layers.first { it.id == id }.animation!!.cels.map { it.layerId to it.frames }
    private fun InkPage.clips(id: String = "f") = AnimationClips.clips(layers.first { it.id == id }.animation!!)

    @Test fun splittingAClipCutsTheHeldCelInTwoAndMergingJoinsThemAgain() {
        val split = AnimationClips.split(page("a" to 4, "b" to 1), "f", 2)
        assertEquals(listOf("a" to 2, "a" to 2, "b" to 1), split.track())
        assertEquals(listOf(0..1, 2..4), split.clips())
        assertEquals(listOf(0..4), AnimationClips.merge(split, "f", 0).clips())
    }

    @Test fun mergingAcrossEmptyFramesHoldsTheFirstClipsLastCelOverThem() {
        val start = page("a" to 2, "" to 2, "b" to 1)
        assertEquals(listOf(0..1, 4..4), start.clips())
        val merged = AnimationClips.merge(start, "f", 1)
        assertEquals(listOf("a" to 4, "b" to 1), merged.track())
        assertEquals(listOf(0..4), merged.clips())
    }

    @Test fun aClipPastedOnAnotherTrackGetsItsCelMadeByCreateAllCorrespondingCels() {
        val other = InkLayer(id = "g", name = "Run", role = LayerRole.FOLDER, animation = AnimationFolder())
        val start = page("a" to 2).let { it.copy(layers = it.layers + other) }
        val pasted = AnimationTrack.paste(start, "g", 0, AnimationClips.pastedCel(start, "g", "a"), 2)
        // Nothing in the other folder shows yet, and the original cel stays where it is.
        assertTrue(pasted.layers.none { it.parentId == "g" })
        assertEquals("f", pasted.layers.first { it.id == "a" }.parentId)
        val made = AnimationClips.createCorrespondingCels(pasted, "g")
        val cel = made.layers.single { it.parentId == "g" }
        assertEquals("A", cel.name)
        assertEquals(listOf(cel.id to 2), made.track("g"))
        // A second run makes nothing new.
        assertEquals(made.layers.size, AnimationClips.createCorrespondingCels(made, "g").layers.size)
    }

    @Test fun aCelPastedWhereTheFolderHasThatNameUsesTheFoldersLayer() {
        val other = InkLayer(id = "g", name = "Run", role = LayerRole.FOLDER, animation = AnimationFolder())
        val own = InkLayer(id = "g1", name = "A", parentId = "g")
        val start = page("a" to 1).let { it.copy(layers = it.layers + other + own) }
        assertEquals("g1", AnimationClips.pastedCel(start, "g", "a"))
    }

    @Test fun withTheTimelineOffEveryCelShowsAndFrameMovesKeepThemShown() {
        val start = AnimationFrames.goTo(page("a" to 1, "b" to 1), 0)
        val off = AnimationTimelineSwitch.toggle(start)
        assertEquals(setOf("a", "b"), off.layers.filter { it.parentId == "f" && it.visible }.map { it.id }.toSet())
        assertEquals(setOf("a", "b"), AnimationFrames.goTo(off, 1).layers.filter { it.parentId == "f" && it.visible }.map { it.id }.toSet())
        val on = AnimationTimelineSwitch.toggle(AnimationFrames.goTo(off, 1))
        assertEquals(listOf("b"), on.layers.filter { it.parentId == "f" && it.visible }.map { it.id })
    }

    @Test fun aKeysHandlesStayInLineUnlessItsCurveIsSplit() {
        val curves = mapOf(0 to listOf(.33f, .33f, .67f, .67f), 10 to listOf(.2f, .6f, .67f, .67f))
        val linked = KeyframeGraphCurves.linked(listOf(0, 10, 20), curves, 10, 0, emptySet())
        val incoming = linked.getValue(0)
        // The incoming handle keeps its reach and turns to the outgoing handle's rate (3 × progress per frame).
        assertEquals(.67f, incoming[2], 1e-4f)
        assertEquals(1f - 3f * .33f, incoming[3], 1e-3f)
        assertTrue(KeyframeGraphCurves.linked(listOf(0, 10, 20), curves, 10, 0, setOf(10)).isEmpty())
    }

    @Test fun settingAKeysPoseKeepsItsGraphEditorHandles() {
        val key = MotionKey(0, curve = listOf(.1f, .2f, .3f, .4f), split = true)
        val page = InkPage(layers = listOf(InkLayer(id = "l", name = "L", motion = LayerMotion(listOf(key, MotionKey(10))))))
        val moved = LayerMotionEdits.setPose(page, "l", 0, LayerPose(x = 5f)).layers.first().motion!!.keyAt(0)!!
        assertEquals(listOf(.1f, .2f, .3f, .4f), moved.curve)
        assertTrue(moved.split)
    }

    @Test fun playingInRealTimeSkipsTheFramesItFellBehindOn() {
        assertEquals(3, PlaybackClock.framesLate(elapsed = 5_000L, shown = 2, period = 1_000L))
        assertEquals(0, PlaybackClock.framesLate(elapsed = 1_500L, shown = 2, period = 1_000L))
    }

    @Test fun surroundingCelKeysShowCelsBelowAndAboveThePickedOne() {
        val cels = listOf("a", "b", "c", "d", "e", "f")
        assertEquals("b", CelMotionKeys.surroundingCel(Key.Four, cels, "c"))
        assertEquals("a", CelMotionKeys.surroundingCel(Key.Three, cels, "c"))
        assertNull(CelMotionKeys.surroundingCel(Key.One, cels, "c"))
        assertEquals("c", CelMotionKeys.surroundingCel(Key.Five, cels, "c"))
        assertEquals("f", CelMotionKeys.surroundingCel(Key.F8, cels, "c"))
    }
}
