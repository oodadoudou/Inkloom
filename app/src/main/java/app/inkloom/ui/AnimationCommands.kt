package app.inkloom.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.document.AnimationCelNames
import app.inkloom.document.AnimationFrames
import app.inkloom.document.InkPage
import app.inkloom.settings.CommandCatalog

/**
 * Whether the timeline is playing and the frame it shows; the timeline dialog plays while it is on.
 * Whoever stops it with a [frame] still set moves the page to that frame, once.
 */
@Stable
internal class AnimationPlayState {
    var playing by mutableStateOf(false)
    var frame by mutableStateOf<Int?>(null)

    /** Stops and hands over the frame playback reached, if it has not been taken yet. */
    fun stop(): Int? {
        playing = false
        return frame.also { frame = null }
    }
}

/**
 * CSP's Animation menu commands: Play/Stop, Go to start / end, Go to previous / next frame, Loop
 * play and the two renames, on the animation folder being drawn in. Each frame move is one page
 * edit, as choosing a frame on the timeline is.
 */
internal class AnimationCommands(
    private val page: () -> InkPage,
    /** The animation folder the commands act on: the one the current layer is in, else the open or only one. */
    private val folderId: () -> String?,
    private val edit: ((InkPage) -> InkPage?) -> Boolean,
    private val openTimeline: (String) -> Unit,
    val play: AnimationPlayState,
) {
    fun run(id: String): Boolean {
        val folder = folderId() ?: return false
        when (id) {
            CommandCatalog.ANIMATION_PLAY_STOP -> {
                play.playing = !play.playing
                if (play.playing) openTimeline(folder)
            }
            CommandCatalog.ANIMATION_GO_TO_START -> frame(AnimationFrames::goToStart)
            CommandCatalog.ANIMATION_GO_TO_END -> frame(AnimationFrames::goToEnd)
            CommandCatalog.ANIMATION_PREVIOUS_FRAME -> frame { AnimationFrames.step(it, -1) }
            CommandCatalog.ANIMATION_NEXT_FRAME -> frame { AnimationFrames.step(it, 1) }
            CommandCatalog.ANIMATION_LOOP_PLAY -> edit(AnimationFrames::toggleLoop)
            CommandCatalog.ANIMATION_RENAME_TIMELINE_ORDER -> edit { AnimationCelNames.renameInTimelineOrder(it, folder) }
            CommandCatalog.ANIMATION_RENAME_LAYER_ORDER -> edit { AnimationCelNames.renameInLayerOrder(it, folder) }
            else -> return false
        }
        // The timeline's own buttons record as auto action steps too; a step the registry runs is not recorded twice.
        PerformedCommands.report(id)
        return true
    }

    /** A frame move stops playback first, as a palette tap does in CSP, and moves on from the frame it reached. */
    private fun frame(change: (InkPage) -> InkPage) {
        val reached = play.stop()
        edit { page -> change(reached?.let { AnimationFrames.goTo(page, it) } ?: page) }
    }

    fun enabled(id: String): Boolean = folderId() != null

    fun selected(id: String): Boolean = when (id) {
        CommandCatalog.ANIMATION_PLAY_STOP -> play.playing
        CommandCatalog.ANIMATION_LOOP_PLAY -> page().transport.loop
        else -> false
    }

    companion object {
        val NONE = AnimationCommands({ InkPage() }, { null }, { false }, {}, AnimationPlayState())
    }
}
