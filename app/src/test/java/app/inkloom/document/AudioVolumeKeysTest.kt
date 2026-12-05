package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioVolumeKeysTest {
    private val clip = AudioClip(name = "Song", assetPath = "/s.wav", sourceMs = 5000, volume = 0f)
    private val page = InkPage(audioTracks = listOf(clip))

    @Test fun theVolumeRisesBetweenTwoKeyframesAndHoldsOutsideThem() {
        val keyed = clip.copy(volumeKeys = listOf(VolumeKey(10, 0f), VolumeKey(20, 1f)))
        assertEquals(0f, AudioVolumeKeys.volumeAt(keyed, 2.0), 0f)
        assertEquals(.5f, AudioVolumeKeys.volumeAt(keyed, 15.0), 1e-6f)
        assertEquals(1f, AudioVolumeKeys.volumeAt(keyed, 40.0), 0f)
    }

    @Test fun aSilentLayerWithALoudKeyframeIsStillMixed() {
        val keyed = AudioVolumeKeys.set(AudioVolumeKeys.toggle(page, clip.track, 0)!!, clip.track, 12, 1f)!!
        assertTrue(AudioMix.audible(keyed))
        val out = FloatArray(8)
        AudioMix.addKeyed(out, FloatArray(8) { 1f }, 0) { 1f }
        assertTrue(out.all { it == 1f })
    }

    @Test fun addingAKeyframeKeepsTheVolumeHeardThereAndASecondTapDeletesIt() {
        val keyed = page.copy(audioTracks = listOf(clip.copy(volumeKeys = listOf(VolumeKey(0, .2f), VolumeKey(10, .6f)))))
        val added = AudioVolumeKeys.toggle(keyed, clip.track, 5)!!
        assertEquals(.4f, AudioVolumeKeys.keyAt(added, clip.track, 5)!!.volume, 1e-6f)
        assertEquals(keyed, AudioVolumeKeys.toggle(added, clip.track, 5))
    }
}
