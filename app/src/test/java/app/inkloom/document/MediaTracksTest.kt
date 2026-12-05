package app.inkloom.document

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTracksTest {
    private val folder = InkLayer(id = "walk", name = "Walk", role = LayerRole.FOLDER,
        animation = AnimationFolder(frameRate = 12, cels = listOf(AnimationCel("w1", 2)), current = "w1"))
    private val page = InkPage(layers = listOf(folder, InkLayer(id = "w1", name = "W1", parentId = "walk")))

    @Test fun aClipIsHeardOnlyFromItsStartFrameForItsLength() {
        val clip = AudioClip(name = "Voice", assetPath = "/a.wav", sourceMs = 5000, startFrame = 12, inMs = 1000, lengthMs = 1000)
        assertNull(MediaTracks.sourceMsAt(clip, 11, 12))
        assertEquals(1000L, MediaTracks.sourceMsAt(clip, 12, 12))
        assertEquals(1500L, MediaTracks.sourceMsAt(clip, 18, 12))
        assertNull("one second at 12 fps ends before frame 24", MediaTracks.sourceMsAt(clip, 24, 12))
    }

    @Test fun theWholePageTimelineRunsUntilTheSoundEnds() {
        val withSound = MediaImports.addAudio(page, AudioClip(name = "Song", assetPath = "/s.wav", sourceMs = 3000, startFrame = 6))
        assertEquals("6 frames before the sound, 3 s of it at 12 fps", 42, AnimationClock.length(withSound, AnimationClock.WHOLE_PAGE))
    }

    @Test fun aMovieLayerShowsItsFrameForEachTimelineFrameAndNothingOutsideItsClip() {
        val withMovie = MediaImports.addMovieLayer(page, "w1", "Movie", "/poster.png", MovieSource("/m.mp4", 2000, startFrame = 2, lengthMs = 500), 1920, 1080)
        val image = MediaTracks.movies(withMovie).single()
        val states = (0 until 8).map { AnimationClock.stateAt(withMovie, AnimationClock.WHOLE_PAGE, it) }
        assertEquals(-1L, states[1].movieTimes[image.id])
        assertEquals(0L, states[2].movieTimes[image.id])
        assertEquals(83L, states[3].movieTimes[image.id])
        assertEquals("half a second at 12 fps is 6 frames", -1L, MediaTracks.movieTimes(withMovie, 8, 12)[image.id])
        assertEquals("the timeline reaches the movie's end", 8, AnimationClock.length(withMovie, AnimationClock.WHOLE_PAGE))
        assert(states[2] != states[3]) { "each movie frame is a frame of its own in exports" }
        val hidden = MovieFrames.staged(withMovie, states[1].movieTimes) { _, _ -> null }
        assertEquals(0, MediaTracks.movies(hidden).size)
        assertEquals("the movie layer sits above the target", "Movie", withMovie.layers[withMovie.layers.indexOfFirst { it.id == "w1" } + 1].name)
        assertNull("not inside the animation folder", withMovie.layers.first { it.id == image.layerId }.parentId)
    }

    @Test fun aStillExportShowsTheMovieFrameOfTheCurrentFrame() {
        val withMovie = MediaImports.addMovieLayer(page, "w1", "Movie", "/poster.png", MovieSource("/m.mp4", 2000, startFrame = 2, lengthMs = 500), 1920, 1080)
        val at3 = MovieFrames.shown(withMovie.copy(transport = AnimationTransport(frame = 3))) { _, ms -> java.io.File("/frames/$ms.png") }
        assertEquals("/frames/83.png", MediaTracks.movies(at3).single().assetPath)
        val before = MovieFrames.shown(withMovie.copy(transport = AnimationTransport(frame = 1))) { _, ms -> java.io.File("/frames/$ms.png") }
        assertEquals("nothing shows before the clip starts", 0, MediaTracks.movies(before).size)
    }

    @Test fun trimmingTheStartKeepsTheEndWhereItWas() {
        val clip = AudioClip(name = "Voice", assetPath = "/a.wav", sourceMs = 5000, inMs = 1000, lengthMs = 2000)
        val trimmed = MediaTracks.trimmedIn(clip, 1500)
        assertEquals(1500L, trimmed.inMs)
        assertEquals(3000L, trimmed.inMs + trimmed.lengthMs)
    }

    @Test fun newFromVideoTakesFramesAtTheChosenRate() {
        val times = MediaExport.frameTimes(1000, 3000, 12)
        assertEquals(24, times.size)
        assertEquals(1000L, times.first())
        assertEquals(1083L, times[1])
    }

    @Test fun repeatedVideoFramesLengthenACelUpToItsLimit() {
        val a = surface("a"); val b = surface("b")
        val video = MediaExport.videoPage(320, 240, 12, listOf(a, null, null, b) + List(300) { null }, AnimationNames())
        val cels = video.layers.first { it.animation != null }.animation!!.cels
        assertEquals("every video frame is a timeline frame", 304, cels.sumOf { it.frames })
        assertEquals(3, cels.first().frames)
        assertEquals(240, cels[1].frames)
        assertEquals("the rest continues on a new cel of the same picture", b, video.layers.first { it.id == cels[2].layerId }.rasterTileSurface)
    }

    @Test fun monoSoundIsHeardOnBothSidesAtTheMixRate() {
        val mono = floatArrayOf(0f, 1f, 0f, -1f)
        val out = AudioMix.resampleStereo(mono, 1, AudioMix.RATE / 2, 8)
        assertArrayEquals(floatArrayOf(0f, 0f, .5f, .5f, 1f, 1f, .5f, .5f, 0f, 0f, -.5f, -.5f, -1f, -1f, -1f, -1f), out, 1e-4f)
    }

    @Test fun aLongSoundIsWrittenWholeAndItsFileSizeMatches() {
        // 25 minutes at 1 fps: longer than the old 10-minute cap, streamed in pieces.
        val frames = 25 * 60
        val quiet = page.copy(audioTracks = listOf(AudioClip(name = "Off", assetPath = "/x.wav", sourceMs = 1000, muted = true)))
        // Counts the bytes and keeps only the header, as a file would take them.
        val header = java.io.ByteArrayOutputStream()
        var written = 0L
        val out = object : java.io.OutputStream() {
            override fun write(b: Int) { if (written < 44) header.write(b); written++ }
            override fun write(b: ByteArray, off: Int, len: Int) { if (written < 44) header.write(b, off, minOf(len, (44 - written).toInt())); written += len }
        }
        AudioMix.streamWav(quiet, 1, 0, frames, out)
        val declared = java.nio.ByteBuffer.wrap(header.toByteArray(), 40, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        assertEquals("the header's size is the data written", written - 44L, declared)
        assertEquals("every second of the timeline is there", frames * AudioMix.RATE * 4L, declared)
    }

    @Test fun aClipShorterThanTheShortestLengthCanBeTrimmedWithoutACrash() {
        val clip = AudioClip(name = "Tick", assetPath = "/t.wav", sourceMs = 30)
        val page = InkPage(audioTracks = listOf(clip))
        for (frames in listOf(-3, -1, 1, 3)) {
            assertEquals(30L, MediaClipEdits.trimAudioEnd(page, clip.id, frames, 24).audioTracks.single().let { it.inMs + it.lengthMs }.coerceAtMost(30L))
            MediaClipEdits.trimAudioStart(page, clip.id, frames, 24)
        }
        assertEquals(30L, MediaTracks.withLength(clip, 40).lengthMs)
        assertEquals(30L, MediaTracks.trimmedIn(clip, 10).lengthMs)
        val withMovie = MediaImports.addMovieLayer(InkPage(), "w1", "Movie", "/poster.png", MovieSource("/m.mp4", 33), 1920, 1080)
        val image = MediaTracks.movies(withMovie).single()
        MediaClipEdits.trimMovieEnd(withMovie, image.id, 1, 24)
        MediaClipEdits.trimMovieStart(withMovie, image.id, 1, 24)
    }

    @Test fun theMixHasNoSilentSampleWhereItsPiecesJoin() {
        // A clip starting part way into a sample (frame 1 at 24 fps is 41 ms) and running past the first 10 s piece.
        val clip = AudioClip(name = "Song", assetPath = "/s.wav", sourceMs = 20_000, startFrame = 1, lengthMs = 15_000)
        val mixed = AudioMix.mix(InkPage(audioTracks = listOf(clip)), 24, 0, 264) { _, _, _, wanted -> FloatArray(wanted * 2) { 1f } }
        val first = 41 * AudioMix.RATE / 1000
        val silent = (first until mixed.size / 2).filter { mixed[it * 2] == 0f }
        assertEquals(emptyList<Int>(), silent)
    }

    @Test fun aSongPlayingAcrossAPieceJoinIsNotRestartedThere() {
        // A decoder gives warm-up silence after each start (as AAC priming or an MP3 bit reservoir do); a song running across
        // the 10 s piece join must be decoded on, not restarted there with a gap.
        var opens = 0
        val warmUp = 1000
        fun source() = object : PcmSource {
            override val rate = AudioMix.RATE
            override val channels = 1
            private var given = 0
            override fun next(): FloatArray? {
                if (given >= 20 * AudioMix.RATE) return null
                return FloatArray(4410) { if (given + it < warmUp) 0f else 1f }.also { given += it.size }
            }
            override fun close() = Unit
        }
        val clip = AudioClip(name = "Song", assetPath = "/s.m4a", sourceMs = 20_000, startFrame = 0, lengthMs = 15_000)
        val pieces = ArrayList<FloatArray>()
        AudioMix.streamClips(InkPage(audioTracks = listOf(clip)), 24, 0, 360, { StreamingClipReader { opens++; source() } }) { pieces += it }
        val mixed = FloatArray(pieces.sumOf { it.size }).also { out -> var at = 0; pieces.forEach { it.copyInto(out, at); at += it.size } }
        val silent = (warmUp until mixed.size / 2).filter { mixed[it * 2] == 0f }
        assertEquals(emptyList<Int>(), silent)
        assertEquals(1, opens)
    }

    @Test fun newFromVideoWithAStartAtOrPastTheEndTakesTheLastFrame() {
        listOf(10_000L, 12_000L).forEach { start ->
            val times = MediaExport.videoFrameTimes(start, 10_000, 10_000, 24)
            assertEquals(1, times.size)
            assertTrue(times.single() in 9_000L until 10_000L)
        }
        assertEquals(listOf(0L, 500L), MediaExport.videoFrameTimes(0, 1_000, 10_000, 2))
    }

    private fun surface(id: String) = RasterTileSurfaceRef(manifestAssetPath = "/tiles/$id.json", surfaceId = id, logicalWidth = 320, logicalHeight = 240, tileSize = 256, revision = 1)

    @Test fun deletingASoundOrMovieKeepsItsFileForUndo() {
        val withSound = MediaImports.addAudio(page, AudioClip(name = "Song", assetPath = "/s.wav", sourceMs = 3000))
        val both = MediaImports.addMovieLayer(withSound, "w1", "Movie", "/poster.png", MovieSource("/m.mp4", 2000), 1920, 1080)
        assertEquals(listOf("/s.wav"), MediaTracks.removedAssetPaths(both, both.copy(audioTracks = emptyList())))
        val movie = MediaTracks.movies(both).single()
        val noMovie = both.copy(elements = both.elements - movie, layers = both.layers.filterNot { it.id == movie.layerId })
        assertEquals(listOf("/m.mp4"), MediaTracks.removedAssetPaths(both, noMovie))
        assertEquals(emptyList<String>(), MediaTracks.removedAssetPaths(both, both))
    }

    @Test fun clipsShorterThanTheShortestLengthCanStillBeEdited() {
        assertEquals(0L, MediaTracks.lastIn(30L))
        assertEquals(false, MediaTracks.lengthAdjustable(30L))
        val movie = MovieSource("/m.mp4", 30L)
        assertEquals(movie, MediaTracks.trimmedIn(movie, 10L))
        assertEquals(movie, MediaTracks.withLength(movie, 100L))
        val long = MovieSource("/m.mp4", 2000L, inMs = 500L, lengthMs = 1000L)
        assertEquals(MovieSource("/m.mp4", 2000L, inMs = 1450L, lengthMs = 50L), MediaTracks.trimmedIn(long, 1800L))
    }
}
