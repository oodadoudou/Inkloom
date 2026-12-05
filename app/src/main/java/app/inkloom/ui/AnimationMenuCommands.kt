package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationClips
import app.inkloom.document.AnimationFrames
import app.inkloom.document.AnimationTimelineSwitch
import app.inkloom.document.InkPage
import app.inkloom.document.LayerMotionEdits
import app.inkloom.settings.AnimationMenuCatalog
import app.inkloom.settings.AnimationMenuPreferences
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences

/** Reads and writes Preferences > Animation's menu switches from a command. */
internal class AnimationMenuAccess(val get: () -> AnimationMenuPreferences, val set: (AnimationMenuPreferences) -> Unit) {
    companion object {
        fun of(settings: () -> AppSettings, onChange: (AppSettings) -> Unit) = AnimationMenuAccess(
            { CanvasPreferences.decode(settings().canvasPreferences).animation.menu },
            { next ->
                val current = settings()
                val preferences = CanvasPreferences.decode(current.canvasPreferences)
                onChange(current.copy(canvasPreferences = preferences.copy(animation = preferences.animation.copy(menu = next)).encode()))
            })
    }
}

/**
 * CSP's Animation menu items of [AnimationMenuCatalog]: the clip edits on the current frame of the
 * folder's track, the graph editor's snaps and split curve, the playback settings, Enable timeline,
 * Show all layer borders and Check previous and next cels with keys.
 */
internal class AnimationMenuCommands(
    private val page: () -> InkPage,
    private val edit: ((InkPage) -> InkPage?) -> Boolean,
    private val play: AnimationPlayState,
    private val openTimeline: (String) -> Unit,
    private val activeLayer: () -> String?,
    private val menu: AnimationMenuAccess?,
) {
    private val ids = AnimationMenuCatalog.commands.mapTo(hashSetOf()) { it.id }

    private companion object {
        val FOLDER_COMMANDS = setOf(AnimationMenuCatalog.CREATE_CELS, AnimationMenuCatalog.MERGE_CLIPS, AnimationMenuCatalog.SPLIT_CLIP,
            AnimationMenuCatalog.CHECK_SURROUNDING_CELS)
    }

    fun handles(id: String) = id in ids

    /** Runs [id] on [folder]; the clip edits and Check surrounding cels need one, the switches do not. */
    fun run(id: String, folder: String?): Boolean {
        val frame = AnimationFrames.current(page())
        if (folder == null && id in FOLDER_COMMANDS) return false
        when (id) {
            AnimationMenuCatalog.CREATE_CELS -> edit { AnimationClips.createCorrespondingCels(it, folder!!) }
            AnimationMenuCatalog.MERGE_CLIPS -> edit { AnimationClips.merge(it, folder!!, frame) }
            AnimationMenuCatalog.SPLIT_CLIP -> edit { AnimationClips.split(it, folder!!, frame) }
            AnimationMenuCatalog.SPLIT_CURVE -> activeLayer()?.let { layer -> edit { KeyframeSplitCurve.toggle(it, layer, frame) } }
            AnimationMenuCatalog.RENDER_CAMERA -> edit { it.copy(transport = it.transport.copy(renderCamera = !it.transport.renderCamera)) }
            AnimationMenuCatalog.ENABLE_TIMELINE -> edit(AnimationTimelineSwitch::toggle)
            AnimationMenuCatalog.SHOW_CAMERA_PATH -> edit { it.copy(transport = it.transport.copy(showCameraPath = !it.transport.showCameraPath)) }
            // CSP's Set as first / last displayed frame: the playback range starts or ends at the current frame.
            AnimationMenuCatalog.SET_FIRST_FRAME -> edit { AnimationFrames.setStart(it, frame) }
            AnimationMenuCatalog.SET_LAST_FRAME -> edit { AnimationFrames.setEnd(it, frame) }
            AnimationMenuCatalog.CHECK_SURROUNDING_CELS -> { play.keyCheckSurrounding = true; play.keyCheck = folder; openTimeline(folder!!) }
            else -> {
                val access = menu ?: return false
                val m = access.get()
                access.set(
                    when (id) {
                        AnimationMenuCatalog.GRAPH_SNAP_X -> m.copy(graphSnapX = !m.graphSnapX)
                        AnimationMenuCatalog.GRAPH_SNAP_Y -> m.copy(graphSnapY = !m.graphSnapY)
                        AnimationMenuCatalog.PLAY_REAL_TIME -> m.copy(playAllFrames = false)
                        AnimationMenuCatalog.PLAY_ALL_FRAMES -> m.copy(playAllFrames = true)
                        AnimationMenuCatalog.RENDER_BEFORE_PLAYBACK -> m.copy(renderBeforePlayback = !m.renderBeforePlayback)
                        AnimationMenuCatalog.PRIORITIZE_SPEED -> m.copy(prioritizeQuality = false)
                        AnimationMenuCatalog.PRIORITIZE_QUALITY -> m.copy(prioritizeQuality = true)
                        AnimationMenuCatalog.SHOW_ALL_LAYER_BORDERS -> m.copy(showAllLayerBorders = !m.showAllLayerBorders)
                        else -> return false
                    })
            }
        }
        return true
    }

    fun selected(id: String): Boolean {
        val m = menu?.get() ?: ActiveCanvasPreferences.value.animation.menu
        return when (id) {
            AnimationMenuCatalog.GRAPH_SNAP_X -> m.graphSnapX
            AnimationMenuCatalog.GRAPH_SNAP_Y -> m.graphSnapY
            AnimationMenuCatalog.PLAY_REAL_TIME -> !m.playAllFrames
            AnimationMenuCatalog.PLAY_ALL_FRAMES -> m.playAllFrames
            AnimationMenuCatalog.RENDER_BEFORE_PLAYBACK -> m.renderBeforePlayback
            AnimationMenuCatalog.PRIORITIZE_SPEED -> !m.prioritizeQuality
            AnimationMenuCatalog.PRIORITIZE_QUALITY -> m.prioritizeQuality
            AnimationMenuCatalog.SHOW_ALL_LAYER_BORDERS -> m.showAllLayerBorders
            AnimationMenuCatalog.RENDER_CAMERA -> page().transport.renderCamera
            AnimationMenuCatalog.ENABLE_TIMELINE -> page().transport.timelineEnabled
            AnimationMenuCatalog.SHOW_CAMERA_PATH -> page().transport.showCameraPath
            AnimationMenuCatalog.SPLIT_CURVE -> activeLayer()?.let { id -> page().layers.firstOrNull { it.id == id } }
                ?.motion?.keyAt(AnimationFrames.current(page()))?.split == true
            else -> false
        }
    }
}

/** CSP's Split curve before and after keyframe on the key at a frame; joining again lines the handles up. */
internal object KeyframeSplitCurve {
    fun toggle(page: InkPage, layerId: String, frame: Int): InkPage {
        val key = page.layers.firstOrNull { it.id == layerId }?.motion?.keyAt(frame) ?: return page
        return LayerMotionEdits.update(page, layerId) { motion ->
            val split = motion.with(key.copy(split = !key.split))
            if (!key.split) return@update split
            val curves = split.keys.associate { it.frame to (it.curve ?: KeyframeGraphCurves.default(it.ease)) }
            KeyframeGraphCurves.linked(split.keys.map { it.frame }, curves, frame, 0, emptySet()).entries
                .fold(split) { m, (at, curve) -> m.keyAt(at)?.let { m.with(it.copy(curve = curve)) } ?: m }
        }
    }
}

/** The Graph editor's Snap to X axis, Snap to Y axis and Split curve before and after keyframe, as the Animation menu runs them. */
@androidx.compose.runtime.Composable
internal fun GraphEditorSwitches(key: app.inkloom.document.MotionKey?, tr: (String, String) -> String) {
    val commands = LocalEditorBridge.current?.commandHost?.animation ?: return
    val menu = LocalCanvasPreferences.current.animation.menu
    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        GraphSwitch(InkloomIcons.SpaceX, tr("Snap to X axis", "对齐到 X 轴"), menu.graphSnapX, true) { commands.run(AnimationMenuCatalog.GRAPH_SNAP_X) }
        GraphSwitch(InkloomIcons.SpaceY, tr("Snap to Y axis", "对齐到 Y 轴"), menu.graphSnapY, true) { commands.run(AnimationMenuCatalog.GRAPH_SNAP_Y) }
        GraphSwitch(InkloomIcons.LinkOff, tr("Split curve before and after keyframe", "在关键帧前后分割曲线"), key?.split == true, key != null) {
            commands.run(AnimationMenuCatalog.SPLIT_CURVE)
        }
    }
}

@androidx.compose.runtime.Composable
private fun GraphSwitch(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = androidx.compose.material3.MaterialTheme.colorScheme
    androidx.compose.material3.IconButton(onClick, androidx.compose.ui.Modifier.size(32.dp)
        .background(if (on) colors.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)),
        enabled = enabled) { androidx.compose.material3.Icon(icon, label, androidx.compose.ui.Modifier.size(18.dp)) }
}
