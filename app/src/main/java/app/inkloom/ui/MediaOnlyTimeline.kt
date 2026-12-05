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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationFrames
import app.inkloom.document.InkPage

/**
 * The Timeline palette of a page with audio or movie layers but no animation folder: the frame grid
 * with the media tracks, frame steps, the Edit timeline tool and the playback settings. Moving the
 * frame shows the movie frame on the canvas and plays the sound when Play audio when moving frames is on.
 */
@Composable
internal fun MediaOnlyTimeline(page: InkPage, onEdit: TimelineEdit, play: AnimationPlayState, tr: (String, String) -> String) {
    val edit = animationEdit(onEdit)
    val frame = AnimationFrames.current(page)
    val rate = MediaTimeline.rate(page)
    val menu = LocalCanvasPreferences.current.animation.menu
    AudioPlaybackSync(page, frame, rate, playing = false, realTime = !menu.playAllFrames, scrub = menu.playAudioWhenMovingFrames)
    Column(Modifier.fillMaxSize().padding(8.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TimelineIconButton(InkloomIcons.SkipStart, tr("Go to start", "移到开头"), true) { edit { AnimationFrames.goTo(it, 0) } }
            TimelineIconButton(InkloomIcons.FramePrevious, tr("Go to previous frame", "移到上一帧"), true) { edit { AnimationFrames.step(it, -1) } }
            Text("${frame + 1}", Modifier.padding(horizontal = 8.dp))
            TimelineIconButton(InkloomIcons.FrameNext, tr("Go to next frame", "移到下一帧"), true) { edit { AnimationFrames.step(it, 1) } }
        }
        PlaybackSettingsRows(page, tr)
        EditTimelineToolRows(play, tr)
        AnimationFrameGrid(page, frame, tr, edit, onSelectCel = {}) { _, _ -> }
        MediaTrackRows(page, rate, edit, tr)
    }
}
