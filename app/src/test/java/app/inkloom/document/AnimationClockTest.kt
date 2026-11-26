package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationClockTest {
    private fun folder(id: String, vararg cels: Pair<String, Int>, rate: Int = 12) =
        InkLayer(id = id, name = id, role = LayerRole.FOLDER, animation = AnimationFolder(frameRate = rate, cels = cels.map { AnimationCel(it.first, it.second) }, current = cels.first().first))

    // A walk of two cels (2 + 1 frames) and an effect of two one-frame cels.
    private val page = InkPage(layers = listOf(
        folder("walk", "w1" to 2, "w2" to 1, rate = 8), InkLayer(id = "w1", name = "W1", parentId = "walk"), InkLayer(id = "w2", name = "W2", parentId = "walk", visible = false),
        folder("fx", "f1" to 1, "f2" to 1), InkLayer(id = "f1", name = "F1", parentId = "fx"), InkLayer(id = "f2", name = "F2", parentId = "fx", visible = false)))

    @Test fun everyFolderLoopsOnTheSamePageClock() {
        val whole = AnimationClock.WHOLE_PAGE
        assertEquals("the longest loop", 3, AnimationClock.length(page, whole))
        val states = AnimationClock.states(page, whole)
        assertEquals(listOf("w1", "w1", "w2"), states.map { it.cels.getValue("walk") })
        assertEquals("the effect loops at its own durations", listOf("f1", "f2", "f1"), states.map { it.cels.getValue("fx") })
        assertEquals("the first folder's rate until the page has its own", 8, AnimationClock.frameRate(page, whole))
        val shown = AnimationClock.pageAt(page, states[1])
        assertEquals(listOf("w1", "f2"), shown.layers.filter { it.parentId != null && it.visible }.map { it.id })
    }

    @Test fun aPageTimelineSetsTheRateAndLength() {
        val timed = page.copy(timeline = PageTimeline(frameRate = 24, frames = 7))
        assertEquals(24, AnimationClock.frameRate(timed, AnimationClock.WHOLE_PAGE))
        assertEquals(7, AnimationClock.length(timed, AnimationClock.WHOLE_PAGE))
        assertEquals("w2", AnimationClock.stateAt(timed, AnimationClock.WHOLE_PAGE, 5).cels["walk"])
        assertEquals("one folder keeps its own loop without keyframes", 3, AnimationClock.length(timed, "walk"))
    }

    @Test fun oneFolderPlaysAsBeforeAndOthersStayFrozen() {
        val states = AnimationClock.states(page, "walk")
        assertEquals(listOf("w1", "w1", "w2"), states.map { it.cels.getValue("walk") })
        assertTrue(states.all { "fx" !in it.cels })
        assertEquals(8, AnimationClock.frameRate(page, "walk"))
        val runs = AnimationClock.runs(states)
        assertEquals(listOf(2, 1), runs.map { it.frames })
        // 2 and 1 frames at 8 fps: 25 and 12.5 hundredths, carried so the total stays 37 or 38.
        val delays = AnimationClock.delaysCentiseconds(runs, 8)
        assertEquals(listOf(25, 13), delays)
        assertEquals(0, AnimationClock.length(page, "missing"))
    }

    @Test fun keyframesRunTheClipOnAndJoinOnlyIdenticalFrames() {
        val moving = LayerMotionEdits.setPose(LayerMotionEdits.setPose(page, "w1", 0, LayerPose.IDENTITY), "w1", 5, LayerPose(x = 10f))
        assertEquals(6, AnimationClock.length(moving, "walk"))
        assertEquals(6, AnimationClock.length(moving, AnimationClock.WHOLE_PAGE))
        val states = AnimationClock.states(moving, "walk")
        assertTrue("frame 0 is at rest", states[0].poses.isEmpty())
        assertEquals(2f, states[1].poses.getValue("w1").x, 1e-4f)
        assertEquals(6, AnimationClock.runs(states).size)
        val withTimeline = moving.copy(timeline = PageTimeline(frames = 12))
        assertEquals("once keyframed, a folder runs to the page length", 12, AnimationClock.length(withTimeline, "walk"))
    }

    @Test fun keyframedOpacityFadesTheLayer() {
        val faded = AnimationClock.pageAt(page, FrameState(poses = mapOf("w1" to LayerPose(opacity = .25f))))
        assertEquals(.25f, faded.layers.first { it.id == "w1" }.opacity, 1e-6f)
    }

    @Test fun oldPagesDecodeWithoutKeyframesOrCamera() {
        val json = kotlinx.serialization.json.Json { classDiscriminator = "type" }
        val old = json.decodeFromString(InkPage.serializer(), """{"id":"p","layers":[{"id":"a","name":"A"}]}""")
        assertNull(old.timeline); assertNull(old.camera); assertNull(old.layers.single().motion)
        val saved = old.copy(timeline = PageTimeline(24, 48), camera = CameraTrack(listOf(CameraKey(3, zoom = 2f, ease = KeyEase.EASE))),
            layers = old.layers.map { it.copy(motion = LayerMotion(listOf(MotionKey(0), MotionKey(10, x = 5f, rotation = 90f)))) })
        assertEquals(saved, json.decodeFromString(InkPage.serializer(), json.encodeToString(InkPage.serializer(), saved)))
        assertTrue("defaults are not written", !json.encodeToString(InkPage.serializer(), old).contains("motion"))
    }
}
