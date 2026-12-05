package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class AnimationFaultHuntTest {
    private val folder = InkLayer(id = "walk", name = "Walk", role = LayerRole.FOLDER,
        animation = AnimationFolder(frameRate = 12, cels = listOf(AnimationCel("w1", 2), AnimationCel("w2", 2)), current = "w1"))
    private val page = InkPage(layers = listOf(folder, InkLayer(id = "w1", name = "1", parentId = "walk"), InkLayer(id = "w2", name = "2", parentId = "walk")))

    @Test fun aTagOnATrackWithNoCelsCanBeSteppedWithoutACrash() {
        val tag = AnimationTag("Run", 2, 3)
        assertEquals(tag, tag.spanning(1, 3, 0))
        assertEquals(AnimationTag("Run", 1, 1), tag.spanning(1, 0, 2))
    }

    @Test fun changingTheFrameRateKeepingTimeKeepsTheSoundInStep() {
        val withSound = MediaImports.addAudio(page, AudioClip(name = "Song", assetPath = "/s.wav", sourceMs = 5000, startFrame = 24,
            volumeKeys = listOf(VolumeKey(36, .5f))))
        val faster = AnimationTimelineEdits.changeFrameRate(withSound, 24, keepTime = true)
        assertEquals(48, faster.audioTracks.single().startFrame)
        assertEquals(72, faster.audioTracks.single().volumeKeys.single().frame)
        // Without keeping time nothing moves.
        assertEquals(24, AnimationTimelineEdits.changeFrameRate(withSound, 24, keepTime = false).audioTracks.single().startFrame)
    }

    @Test fun changingTheFrameRateKeepingTimeKeepsLayerAndCameraKeysInStep() {
        val keyed = page.copy(layers = page.layers.map { if (it.id != "w1") it else it.copy(motion = LayerMotion(listOf(MotionKey(0), MotionKey(6, x = .2f)), maskKeys = listOf(MotionKey(3)))) },
            camera = CameraTrack(listOf(CameraKey(0), CameraKey(9, zoom = 2f))))
        val faster = AnimationTimelineEdits.changeFrameRate(keyed, 24, keepTime = true)
        val motion = faster.layers.first { it.id == "w1" }.motion!!
        assertEquals(listOf(0, 12), motion.keys.map { it.frame })
        assertEquals(listOf(6), motion.maskKeys.map { it.frame })
        assertEquals(listOf(0, 18), faster.camera!!.keys.map { it.frame })
        assertEquals(.2f, motion.at(12).x, 1e-6f)
    }

    @Test fun clipSplitsBelongToTheirTimeline() {
        val split = AnimationEdits.update(page, "walk") { it.copy(clipSplits = listOf(1)) }
        val second = AnimationTimelineEdits.duplicate(split, "Timeline 2", "t2")
        val unsplit = AnimationEdits.update(second, "walk") { it.copy(clipSplits = emptyList()) }
        val first = AnimationTimelineEdits.switchTo(unsplit, "main")
        assertEquals(listOf(1), first.layers.first { it.id == "walk" }.animation!!.clipSplits)
        assertEquals(emptyList<Int>(), AnimationTimelineEdits.switchTo(first, "t2").layers.first { it.id == "walk" }.animation!!.clipSplits)
    }

    @Test fun trimmingAClipStartKeepsItsEndFrame() {
        val clip = AudioClip(name = "Voice", assetPath = "/a.wav", sourceMs = 5000, startFrame = 0, inMs = 1000, lengthMs = 1000)
        val withClip = MediaImports.addAudio(page, clip)
        listOf(1, 2, -1, -3).forEach { by ->
            val trimmed = MediaClipEdits.trimAudioStart(withClip, clip.id, by, 24).audioTracks.single()
            assertEquals("dragged by $by", 24, MediaTracks.endFrame(trimmed.startFrame, trimmed.lengthMs, 24))
        }
    }

    @Test fun nextCelPassesOverACelPastedByNameOnly() {
        val animation = folder.animation!!.copy(cels = listOf(AnimationCel("w1"), AnimationCel(AnimationClips.pending("9")), AnimationCel("w2")))
        assertEquals("w2", AnimationCelNavigation.step(animation, 1))
    }
}
