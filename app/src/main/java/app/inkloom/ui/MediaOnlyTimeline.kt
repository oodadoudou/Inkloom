package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationFrames
import app.inkloom.document.InkPage

/**
 * The Timeline palette of a page with audio or movie layers but no animation folder: the frame grid
 * with the media tracks, frame steps, the Edit timeline tool and the playback settings. Moving the
 * frame shows the movie frame on the canvas and plays the sound when Play audio when moving frames is on.
 * Play runs the canvas through the frames with the sound.
 */
@Composable
internal fun MediaOnlyTimeline(page: InkPage, onEdit: TimelineEdit, play: AnimationPlayState, tr: (String, String) -> String) {
    val edit = animationEdit(onEdit)
    val frame = AnimationFrames.current(page)
    val rate = MediaTimeline.rate(page)
    val menu = LocalCanvasPreferences.current.animation.menu
    val latestPage by rememberUpdatedState(page)
    val latestEdit by rememberUpdatedState(edit)
    // Play: the canvas runs through the frames at the timeline's rate; stopping lands the page on the frame reached.
    LaunchedEffect(play.playing) {
        if (!play.playing) { play.canvasFrame?.let { at -> play.canvasFrame = null; latestEdit { AnimationFrames.goTo(it, at) } }; return@LaunchedEffect }
        val length = MediaTimeline.extent(latestPage).coerceAtLeast(1)
        var at = AnimationFrames.current(latestPage).takeIf { it < length } ?: 0
        play.canvasFrame = at
        val clock = PlaybackClock(rate, realTime = !menu.playAllFrames)
        while (true) {
            var steps = clock.next()
            while (steps-- > 0) at = (at + 1).takeIf { it < length } ?: if (latestPage.transport.loop) 0 else { play.playing = false; return@LaunchedEffect }
            play.canvasFrame = at
        }
    }
    DisposableEffect(Unit) { onDispose { play.canvasFrame?.let { at -> play.canvasFrame = null; play.playing = false; latestEdit { AnimationFrames.goTo(it, at) } } } }
    val shown = play.canvasFrame ?: frame
    AudioPlaybackSync(page, shown, rate, playing = play.playing, realTime = !menu.playAllFrames, scrub = menu.playAudioWhenMovingFrames)
    Column(Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TimelineIconButton(InkloomIcons.SkipStart, tr("Go to start", "移到开头"), true) { edit { AnimationFrames.goTo(it, 0) } }
            TimelineIconButton(InkloomIcons.FramePrevious, tr("Go to previous frame", "移到上一帧"), true) { edit { AnimationFrames.step(it, -1) } }
            TimelineIconButton(if (play.playing) InkloomIcons.Stop else InkloomIcons.Play, tr("Play/Stop", "播放/停止"), true) { play.playing = !play.playing }
            Text("${shown + 1}", Modifier.padding(horizontal = 8.dp))
            TimelineIconButton(InkloomIcons.FrameNext, tr("Go to next frame", "移到下一帧"), true) { edit { AnimationFrames.step(it, 1) } }
        }
        PlaybackSettingsRows(page, tr)
        EditTimelineToolRows(play, tr)
        AnimationFrameGrid(page, frame, tr, edit, onSelectCel = {}) { _, _ -> }
        MediaTrackRows(page, rate, edit, tr)
    }
}
