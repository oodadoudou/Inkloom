package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineClipEditsTest {
    private fun page(vararg cels: Pair<String, Int>): InkPage {
        val ids = cels.map { it.first }.filter { it.isNotEmpty() }.distinct()
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = cels.map { (id, n) -> AnimationCel(id, n) }, current = cels.first().first))
        return InkPage(layers = listOf(folder) + ids.map { InkLayer(id = it, name = it.uppercase(), parentId = "f") })
    }
    private fun InkPage.track() = layers.first { it.id == "f" }.animation!!.cels.map { it.layerId to it.frames }
    private fun InkPage.clips() = AnimationClips.clips(layers.first { it.id == "f" }.animation!!)

    @Test fun movingAClipCarriesAllItsCelsAndItStaysAClipBesideItsNeighbour() {
        val start = page("a" to 2, "b" to 1, "" to 3, "c" to 2)
        val moved = AnimationClipMoves.move(start, "f", 0..2, 3)
        assertEquals(listOf("" to 3, "a" to 2, "b" to 1, "c" to 2), moved.track())
        assertEquals(listOf(3..5, 6..7), moved.clips())
    }

    @Test fun trimmingAClipsEndsHoldsOrCutsItsEndCels() {
        val start = page("a" to 2, "b" to 2)
        assertEquals(listOf("" to 1, "a" to 1, "b" to 4), AnimationClipMoves.trim(start, "f", 0..3, 1, 2).track())
        assertEquals(listOf(0..0), AnimationClipMoves.trim(start, "f", 0..3, 0, -9).clips())
    }

    private val sound = AudioClip(id = "s", name = "Song", assetPath = "/song.m4a", sourceMs = 10_000L, startFrame = 4)
    private val audioPage = InkPage(audioTracks = listOf(sound))

    @Test fun splittingASoundAtAFrameKeepsItsTimingAndMergingRestoresIt() {
        val split = MediaClipEdits.splitAudio(audioPage, "s", 10, 10)!!
        val (first, second) = split.audioTracks
        assertEquals(600L, first.lengthMs)
        assertEquals(10, second.startFrame); assertEquals(600L, second.inMs); assertEquals(first.track, second.track)
        assertEquals(MediaTracks.sourceMsAt(sound, 15, 10), MediaTracks.sourceMsAt(second, 15, 10))
        val merged = MediaClipEdits.mergeAudio(split, "s", 10)!!.audioTracks.single()
        assertEquals(sound.lengthMs, merged.lengthMs); assertEquals(sound.inMs, merged.inMs)
        assertNull(MediaClipEdits.splitAudio(audioPage, "s", 4, 10))
    }

    @Test fun trimmingASoundsStartKeepsItsEndOnTheSameFrame() {
        val shorter = MediaClipEdits.trimAudioEnd(audioPage, "s", -20, 10).audioTracks.single()
        val trimmed = MediaClipEdits.trimAudioStart(InkPage(audioTracks = listOf(shorter)), "s", 3, 10).audioTracks.single()
        assertEquals(7, trimmed.startFrame); assertEquals(300L, trimmed.inMs)
        assertEquals(MediaTracks.endFrame(shorter.startFrame, shorter.lengthMs, 10), MediaTracks.endFrame(trimmed.startFrame, trimmed.lengthMs, 10))
        assertEquals(0, MediaClipEdits.trimAudioStart(audioPage, "s", -9, 10).audioTracks.single().inMs)
    }
}
