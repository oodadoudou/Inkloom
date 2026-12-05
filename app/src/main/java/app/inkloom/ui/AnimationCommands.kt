package app.inkloom.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.document.AnimationCelNames
import app.inkloom.document.AnimationEdits
import app.inkloom.document.AnimationLightTable
import app.inkloom.document.OnionSkin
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
    /** The animation folder whose cels Check cel motion by key input shows, while its dialog is open. */
    var keyCheck by mutableStateOf<String?>(null)
    /** The key check is CSP's Check previous and next cels with keys. */
    var keyCheckSurrounding by mutableStateOf(false)
    /** CSP's Render before starting playback: the preview is rendering the played frames first. */
    var preparing by mutableStateOf(false)
    /** Go to specified frame's dialog is open. */
    var goToFrame by mutableStateOf(false)
    /** The cel the key check shows on screen (folder, cel), without changing the page. */
    var keyPreview by mutableStateOf<Pair<String, String>?>(null)
    /** The frame the canvas shows while the media-only Timeline plays, without changing the page. */
    var canvasFrame by mutableStateOf<Int?>(null)
    /** The key check's Only check visible layers: hidden cels are skipped. */
    var keyOnlyVisible by mutableStateOf(false)
    /** The key check's Prioritize display speed: onion skins are not drawn while checking, so each cel shows sooner. */
    var keyFast by mutableStateOf(false)
    /** CSP's Light table tool is on, and the light table layer it acts on. */
    var lightTableTool by mutableStateOf(false)
    var lightTableEntry by mutableStateOf<String?>(null)
    /** CSP's Edit timeline tool is on: a click or a drag on the canvas moves between frames. */
    var editTimelineTool by mutableStateOf(false)
    /** CSP's Edit layers with active keyframes: this layer shows unmoved, the others half see-through. */
    var editingKeyedLayer by mutableStateOf<String?>(null)
    /** A keyframe copied or cut on the timeline, for Paste. */
    var copiedKey by mutableStateOf<app.inkloom.document.MotionKey?>(null)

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
    /** The layer selected in the Layer palette, which Register selected layer puts on the light table. */
    private val activeLayer: () -> String? = { null },
    /** Preferences > Animation's menu switches (Playback settings, graph snaps, Show all layer borders). */
    private val menu: AnimationMenuAccess? = null,
) {
    private val more = AnimationMenuCommands(page, edit, play, openTimeline, activeLayer, menu)

    /** Changes Preferences > Animation's menu switches (the Edit timeline tool's settings live there too). */
    fun changeMenu(change: (app.inkloom.settings.AnimationMenuPreferences) -> app.inkloom.settings.AnimationMenuPreferences) {
        menu?.let { it.set(change(it.get())) }
    }

    fun run(id: String): Boolean {
        // The Edit timeline tool also steps through a page that has only audio and movie layers.
        if (id == CommandCatalog.ANIMATION_EDIT_TIMELINE_TOOL) { play.editTimelineTool = !play.editTimelineTool; PerformedCommands.report(id); return true }
        val folder = folderId()
        // The playback settings and Enable timeline also serve a page with only audio and movie layers.
        if (more.handles(id)) return more.run(id, folder).also { if (it) PerformedCommands.report(id) }
        if (folder == null) return false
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
            CommandCatalog.ANIMATION_ONION_SKIN -> edit { page ->
                AnimationEdits.update(page, folder) { it.copy(onionSkin = if (it.onionSkin == null) OnionSkin() else null) }
            }
            CommandCatalog.ANIMATION_LIGHT_TABLE -> edit { page ->
                AnimationEdits.update(page, folder) { it.copy(lightTable = it.lightTable.copy(shown = !it.lightTable.shown)) }
            }
            // To the cel-specific light table of the cel being drawn, or the general one without a cel.
            CommandCatalog.ANIMATION_LIGHT_TABLE_REGISTER -> activeLayer()?.let { layer -> edit { page ->
                AnimationLightTable.register(page, folder, currentCel(page, folder), listOf(layer), ActiveCanvasPreferences.value.animation.lightTableLayer())
            } }
            CommandCatalog.ANIMATION_LIGHT_TABLE_CLEAR -> edit { page -> AnimationLightTable.deregisterAll(page, folder, currentCel(page, folder)) }
            CommandCatalog.ANIMATION_CHECK_CEL_MOTION -> { play.keyCheckSurrounding = false; play.keyCheck = folder; openTimeline(folder) }
            CommandCatalog.ANIMATION_LIGHT_TABLE_TOOL -> play.lightTableTool = !play.lightTableTool
            CommandCatalog.ANIMATION_LOCK_CEL -> edit { AnimationLightTable.toggleLock(it, folder) }
            CommandCatalog.ANIMATION_REGISTER_ONION -> edit { AnimationLightTable.registerOnionSkin(it, folder) }
            CommandCatalog.ANIMATION_PREVIOUS_KEYFRAME, CommandCatalog.ANIMATION_NEXT_KEYFRAME -> activeLayer()?.let { layer -> frame { page ->
                AnimationKeyCommands.keyframeStep(page, layer, if (id == CommandCatalog.ANIMATION_NEXT_KEYFRAME) 1 else -1)?.let { AnimationFrames.goTo(page, it) } ?: page
            } }
            CommandCatalog.ANIMATION_GO_TO_FRAME -> { play.goToFrame = true; openTimeline(folder) }
            CommandCatalog.ANIMATION_EDIT_KEYED_LAYER -> play.editingKeyedLayer = if (play.editingKeyedLayer == null) activeLayer() else null
            CommandCatalog.ANIMATION_ENABLE_KEYFRAMES, CommandCatalog.ANIMATION_ADD_KEYFRAME, CommandCatalog.ANIMATION_DELETE_KEYFRAME,
            CommandCatalog.ANIMATION_KEY_HOLD, CommandCatalog.ANIMATION_KEY_LINEAR, CommandCatalog.ANIMATION_KEY_SMOOTH ->
                activeLayer()?.let { layer -> edit { page -> AnimationKeyCommands.run(page, layer, id) } }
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

    private fun currentCel(page: InkPage, folder: String): String? =
        page.layers.firstOrNull { it.id == folder }?.animation?.let(AnimationLightTable::targetCel)

    /** A page edit as the commands make it: one undo step. */
    fun pageEdit(change: (InkPage) -> InkPage?): Boolean = edit(change)

    fun enabled(id: String): Boolean = folderId() != null || id == CommandCatalog.ANIMATION_EDIT_TIMELINE_TOOL

    fun selected(id: String): Boolean = if (more.handles(id)) more.selected(id) else when (id) {
        CommandCatalog.ANIMATION_PLAY_STOP -> play.playing
        CommandCatalog.ANIMATION_LOOP_PLAY -> page().transport.loop
        CommandCatalog.ANIMATION_ONION_SKIN -> folderId()?.let { id -> page().layers.firstOrNull { it.id == id }?.animation?.onionSkin } != null
        CommandCatalog.ANIMATION_LIGHT_TABLE_TOOL -> play.lightTableTool
        CommandCatalog.ANIMATION_EDIT_TIMELINE_TOOL -> play.editTimelineTool
        CommandCatalog.ANIMATION_LOCK_CEL -> folderId()?.let { id -> page().layers.firstOrNull { it.id == id }?.animation?.lightTable?.lockedCel } != null
        CommandCatalog.ANIMATION_LIGHT_TABLE -> folderId()?.let { id -> page().layers.firstOrNull { it.id == id }?.animation?.lightTable?.shown } == true
        else -> false
    }

    companion object {
        val NONE = AnimationCommands({ InkPage() }, { null }, { false }, {}, AnimationPlayState())
    }
}

/** CSP's Animation › Edit track keyframe items, on the selected layer at the current frame. */
internal object AnimationKeyCommands {
    /** CSP's Previous / Next keyframe: the layer's key before or after the current frame, or null. */
    fun keyframeStep(page: InkPage, layerId: String, by: Int): Int? {
        val frames = page.layers.firstOrNull { it.id == layerId }?.motion?.keys?.map { it.frame }?.sorted() ?: return null
        val now = AnimationFrames.current(page)
        return if (by > 0) frames.firstOrNull { it > now } else frames.lastOrNull { it < now }
    }

    /** CSP's Paste: [key] at [frame] on [layerId], replacing a key there; Cut is Copy then Delete. */
    fun paste(page: InkPage, layerId: String, frame: Int, key: app.inkloom.document.MotionKey): InkPage =
        app.inkloom.document.LayerMotionEdits.update(page, layerId) { it.with(key.copy(frame = frame)) }

    fun run(page: InkPage, layerId: String, id: String): InkPage {
        val frame = AnimationFrames.current(page)
        val motion = page.layers.firstOrNull { it.id == layerId }?.motion
        fun ease(ease: app.inkloom.document.KeyEase) = motion?.keyAt(frame)?.let { key ->
            app.inkloom.document.LayerMotionEdits.update(page, layerId) { it.with(key.copy(ease = ease)) }
        } ?: page
        // As in CSP and the timeline's keyframe section, keys are edited only while the layer's keyframes are on.
        if (id != CommandCatalog.ANIMATION_ENABLE_KEYFRAMES && motion?.enabled == false) return page
        return when (id) {
            CommandCatalog.ANIMATION_ENABLE_KEYFRAMES -> if (motion == null) app.inkloom.document.LayerMotionEdits.setPose(page, layerId, frame, app.inkloom.document.LayerPose.IDENTITY)
                else app.inkloom.document.LayerMotionEdits.update(page, layerId) { it.copy(enabled = !it.enabled) }
            CommandCatalog.ANIMATION_ADD_KEYFRAME -> app.inkloom.document.LayerMotionEdits.setPose(page, layerId, frame, motion?.at(frame) ?: app.inkloom.document.LayerPose.IDENTITY)
            CommandCatalog.ANIMATION_DELETE_KEYFRAME -> app.inkloom.document.LayerMotionEdits.update(page, layerId) { it.without(frame) }
            CommandCatalog.ANIMATION_KEY_HOLD -> ease(app.inkloom.document.KeyEase.HOLD)
            CommandCatalog.ANIMATION_KEY_LINEAR -> ease(app.inkloom.document.KeyEase.LINEAR)
            CommandCatalog.ANIMATION_KEY_SMOOTH -> ease(app.inkloom.document.KeyEase.EASE)
            else -> page
        }
    }
}
