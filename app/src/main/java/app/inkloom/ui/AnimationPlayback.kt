package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import kotlinx.coroutines.delay

/**
 * CSP's Playback settings timing: Play in real time keeps to the frame rate and drops the frames it
 * falls behind on; Play all frames shows every frame, however long each takes.
 */
internal class PlaybackClock(rate: Int, private val realTime: Boolean, private val now: () -> Long = System::nanoTime) {
    private val period = 1_000_000_000L / rate.coerceIn(1, 60)
    private val began = now()
    private var shown = 0L

    /** Waits for the next frame and gives how many frames playback moves on. */
    suspend fun next(): Int {
        if (!realTime) { delay(period / 1_000_000L); return 1 }
        shown++
        val wait = began + shown * period - now()
        if (wait > 0) delay(wait / 1_000_000L)
        val late = framesLate(now() - began, shown, period)
        shown += late
        return 1 + late
    }

    companion object {
        /** Frames due by [elapsed] nanoseconds beyond the [shown] ones, at one per [period]. */
        fun framesLate(elapsed: Long, shown: Long, period: Long): Int = (elapsed / period - shown).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    }
}

/** CSP's Prioritize speed / Prioritize quality: the width playback previews render at. */
internal object PlaybackQuality {
    private const val SPEED_WIDTH = 320
    private const val QUALITY_WIDTH = 960

    fun previewWidth(page: InkPage, quality: Boolean): Int {
        val visible = PageCropTransform.visibleWidth(page).toInt().coerceAtLeast(1)
        // Pixel art previews at its own size and is enlarged without smoothing.
        if (page.pixelArt) return visible.coerceAtMost(2048)
        return if (quality) visible.coerceAtMost(QUALITY_WIDTH) else SPEED_WIDTH.coerceAtMost(visible)
    }
}

/** CSP's Playback settings and Timeline > Enable timeline, in the timeline: they run as the Animation menu items do. */
@androidx.compose.runtime.Composable
internal fun PlaybackSettingsRows(page: InkPage, tr: (String, String) -> String) {
    val commands = LocalEditorBridge.current?.commandHost?.animation ?: return
    val menu = LocalCanvasPreferences.current.animation.menu
    StudioCheckRow(tr("Enable timeline", "启用时间轴"), page.transport.timelineEnabled, { commands.run(app.inkloom.settings.AnimationMenuCatalog.ENABLE_TIMELINE) })
    StudioSegmented(listOf(tr("Play in real time", "实时播放"), tr("Play all frames", "播放所有帧")), if (menu.playAllFrames) 1 else 0, { i ->
        commands.run(if (i == 1) app.inkloom.settings.AnimationMenuCatalog.PLAY_ALL_FRAMES else app.inkloom.settings.AnimationMenuCatalog.PLAY_REAL_TIME)
    })
    StudioSegmented(listOf(tr("Prioritize speed", "速度优先"), tr("Prioritize quality", "画质优先")), if (menu.prioritizeQuality) 1 else 0, { i ->
        commands.run(if (i == 1) app.inkloom.settings.AnimationMenuCatalog.PRIORITIZE_QUALITY else app.inkloom.settings.AnimationMenuCatalog.PRIORITIZE_SPEED)
    })
    StudioCheckRow(tr("Render before starting playback", "播放前渲染"), menu.renderBeforePlayback, { commands.run(app.inkloom.settings.AnimationMenuCatalog.RENDER_BEFORE_PLAYBACK) })
    if (page.audioTracks.isNotEmpty()) PlayAudioWhenMovingRow(menu.playAudioWhenMovingFrames, tr)
}

/** Icons of the Animation menu items in [app.inkloom.settings.AnimationMenuCatalog], for Quick Access and the command list. */
internal fun animationMenuIcon(id: String): androidx.compose.ui.graphics.vector.ImageVector? = when (id) {
    app.inkloom.settings.AnimationMenuCatalog.CREATE_CELS -> InkloomIcons.Plus
    app.inkloom.settings.AnimationMenuCatalog.MERGE_CLIPS -> InkloomIcons.Merge
    app.inkloom.settings.AnimationMenuCatalog.SPLIT_CLIP -> InkloomIcons.Cut
    app.inkloom.settings.AnimationMenuCatalog.GRAPH_SNAP_X -> InkloomIcons.SpaceX
    app.inkloom.settings.AnimationMenuCatalog.GRAPH_SNAP_Y -> InkloomIcons.SpaceY
    app.inkloom.settings.AnimationMenuCatalog.SPLIT_CURVE -> InkloomIcons.LinkOff
    app.inkloom.settings.AnimationMenuCatalog.PLAY_REAL_TIME, app.inkloom.settings.AnimationMenuCatalog.PLAY_ALL_FRAMES -> InkloomIcons.Play
    app.inkloom.settings.AnimationMenuCatalog.RENDER_CAMERA -> InkloomIcons.Film
    app.inkloom.settings.AnimationMenuCatalog.RENDER_BEFORE_PLAYBACK -> InkloomIcons.Download
    app.inkloom.settings.AnimationMenuCatalog.PRIORITIZE_SPEED, app.inkloom.settings.AnimationMenuCatalog.PRIORITIZE_QUALITY -> InkloomIcons.Sliders
    app.inkloom.settings.AnimationMenuCatalog.ENABLE_TIMELINE -> InkloomIcons.Timeline
    app.inkloom.settings.AnimationMenuCatalog.SHOW_ALL_LAYER_BORDERS -> InkloomIcons.Square
    app.inkloom.settings.AnimationMenuCatalog.CHECK_SURROUNDING_CELS -> InkloomIcons.Keyboard
    app.inkloom.settings.AnimationMenuCatalog.SHOW_CAMERA_PATH -> InkloomIcons.Film
    app.inkloom.settings.AnimationMenuCatalog.SET_FIRST_FRAME -> InkloomIcons.SkipStart
    app.inkloom.settings.AnimationMenuCatalog.SET_LAST_FRAME -> InkloomIcons.SkipEnd
    else -> null
}
