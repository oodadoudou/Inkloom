package app.inkloom.ui

import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.document.AudioClip
import app.inkloom.document.AudioVolumeKeys
import app.inkloom.document.InkPage
import app.inkloom.document.MediaTracks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** How far (ms) a playing track may drift from the playhead before it is moved back. */
private const val DRIFT_MS = 120
/** The least sound (ms) a frame plays with Play audio when moving frames. */
private const val SCRUB_MS = 80L

/**
 * The page's audio tracks heard with the timeline at [frame] ([frameRate] a second). Real-time
 * playback ([playing] and [realTime]) plays them in step; Play all frames is silent, as CSP is,
 * unless [scrub] (Play audio when moving frames) plays each frame's sound as it is reached. When
 * stopped, moving to a frame with [scrub] plays that frame's sound.
 */
@Composable
internal fun AudioPlaybackSync(page: InkPage, frame: Int, frameRate: Int, playing: Boolean, realTime: Boolean, scrub: Boolean) {
    val clips = page.audioTracks
    if (clips.isEmpty()) return
    val paths = clips.map { it.assetPath }.distinct()
    var players by remember { mutableStateOf<Map<String, MediaPlayer>>(emptyMap()) }
    LaunchedEffect(paths) {
        val opened = withContext(Dispatchers.IO) {
            paths.associateWith { path -> runCatching { MediaPlayer().apply { setDataSource(path); prepare() } }.getOrNull() }
                .filterValues { it != null }.mapValues { it.value!! }
        }
        val previous = players
        players = opened
        previous.values.forEach { runCatching { it.release() } }
    }
    DisposableEffect(Unit) { onDispose { players.values.forEach { runCatching { it.release() } }; players = emptyMap() } }
    // A clip is heard through its sound's player; two clips of one sound share it, the later one winning.
    fun heard(): List<Pair<AudioClip, MediaPlayer>> = clips.filterNot { it.muted }.mapNotNull { clip -> players[clip.assetPath]?.let { clip to it } }
    LaunchedEffect(players, frame, playing, realTime, clips) {
        val active = heard()
        val atFrame = active.mapNotNull { (clip, player) -> MediaTracks.sourceMsAt(clip, frame, frameRate)?.let { Triple(clip, player, it) } }
        val sounding = atFrame.map { it.second }.toSet()
        players.values.filter { it !in sounding }.forEach { runCatching { if (it.isPlaying) it.pause() } }
        if (playing && realTime) {
            atFrame.forEach { (clip, player, ms) ->
                runCatching {
                    val volume = AudioVolumeKeys.volumeAt(clip, frame.toDouble()); player.setVolume(volume, volume)
                    if (!player.isPlaying || abs(player.currentPosition - ms) > DRIFT_MS) player.seekTo(ms, MediaPlayer.SEEK_CLOSEST)
                    if (!player.isPlaying) player.start()
                }
            }
            return@LaunchedEffect
        }
        atFrame.forEach { (_, player, _) -> runCatching { if (player.isPlaying) player.pause() } }
        if (!scrub || atFrame.isEmpty()) return@LaunchedEffect
        // One frame's sound, then quiet until the next frame is reached.
        atFrame.forEach { (clip, player, ms) ->
            runCatching { val volume = AudioVolumeKeys.volumeAt(clip, frame.toDouble()); player.setVolume(volume, volume); player.seekTo(ms, MediaPlayer.SEEK_CLOSEST); player.start() }
        }
        delay(maxOf(SCRUB_MS, 1000L / frameRate.coerceIn(1, 60)))
        atFrame.forEach { (_, player, _) -> runCatching { if (player.isPlaying) player.pause() } }
    }
}
