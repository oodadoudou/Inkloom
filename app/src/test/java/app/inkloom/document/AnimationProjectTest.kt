package app.inkloom.document

import app.inkloom.settings.CanvasPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationProjectTest {
    private fun page() = InkPage(layers = listOf(
        InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER, animation = AnimationFolder(frameRate = 12, cels = listOf(AnimationCel("a", 2), AnimationCel("b", 2)), current = "a")),
        InkLayer(id = "a", name = "1", parentId = "f"), InkLayer(id = "b", name = "2", parentId = "f")))

    private fun InkPage.cels() = layers.first { it.id == "f" }.animation!!.cels.map { it.layerId to it.frames }

    @Test fun eachTimelineKeepsItsOwnCelsAndSwitchingBackRestoresThem() {
        val added = AnimationTimelineEdits.add(page(), "Timeline 2", id = "t2")
        assertTrue(added.cels().isEmpty())
        assertEquals("Timeline 2", added.timelines.currentName)
        val back = AnimationTimelineEdits.switchTo(added, "main")
        assertEquals(listOf("a" to 2, "b" to 2), back.cels())
        val copy = AnimationTimelineEdits.duplicate(back, "Copy", id = "c")
        assertEquals(listOf("a" to 2, "b" to 2), copy.cels())
        assertEquals(3, AnimationTimelineEdits.list(copy).size)
        val deleted = AnimationTimelineEdits.delete(copy, "c")
        assertEquals(2, AnimationTimelineEdits.list(deleted).size)
    }

    @Test fun changeFrameRateKeepsTheRunningTimeWhenAsked() {
        val doubled = AnimationTimelineEdits.changeFrameRate(page(), 24, keepTime = true)
        assertEquals(listOf("a" to 4, "b" to 4), doubled.cels())
        assertEquals(24, doubled.layers.first { it.id == "f" }.animation!!.frameRate)
        assertEquals(listOf("a" to 2, "b" to 2), AnimationTimelineEdits.changeFrameRate(page(), 24, keepTime = false).cels())
    }

    @Test fun timelineLabelsAreUniqueAndTrackLabelsCoverTheirRange() {
        val labelled = AnimationLabels.createTimelineLabel(page(), 3, "Hit")!!
        assertNull(AnimationLabels.createTimelineLabel(labelled, 5, "Hit"))
        assertEquals(listOf(3), labelled.timelineLabels.map { it.frame })
        val track = AnimationLabels.createTrackLabel(page(), "f", 1, "Pan", 3)
        assertEquals(listOf(TrackLabel(1, "Pan", 3)), track.layers.first { it.id == "f" }.animation!!.labels)
        assertTrue(AnimationLabels.deleteTrackLabel(track, "f", 3).layers.first { it.id == "f" }.animation!!.labels.isEmpty())
    }

    @Test fun framesShowAsTheProjectCountsThem() {
        assertEquals("1", AnimationProject().frameLabel(0, 12))
        assertEquals("0", AnimationProject(startFrame = 0).frameLabel(0, 12))
        assertEquals("1+2", AnimationProject(playbackTime = PlaybackTimeDisplay.SECONDS_FRAMES).frameLabel(13, 12))
        assertEquals("00:01:02", AnimationProject(playbackTime = PlaybackTimeDisplay.TIMECODE).frameLabel(13, 12))
    }

    @Test fun exportsShowOnlyTheOutputFrame() {
        val frame = AnimationExport.Rendered(IntArray(16) { it }, 4, 4)
        val cropped = AnimationExport.outputFrame(frame, PageArea(.25f, .25f, .75f, .75f))
        assertEquals(2, cropped.width); assertEquals(2, cropped.height)
        assertEquals(listOf(5, 6, 9, 10), cropped.pixels.toList())
    }

    @Test fun animationPreferencesStartAsInklooomBehavedAndRoundTrip() {
        val old = CanvasPreferences.decode("""{"angleStep":15.0}""")
        assertTrue(old.animation.addCelWhenAddingLayer)
        val changed = old.copy(animation = old.animation.copy(addCelWhenAddingLayer = false, lightTableColorMode = AnimationColorMode.MONOCHROME))
        assertEquals(changed, CanvasPreferences.decode(changed.encode()))
        assertEquals(AnimationColorMode.MONOCHROME, changed.animation.lightTableLayer().colorMode)
    }
}
