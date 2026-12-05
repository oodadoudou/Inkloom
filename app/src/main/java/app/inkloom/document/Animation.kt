package app.inkloom.document

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * One entry on the timeline: a layer of the animation folder shown for [frames] frames, or, with
 * [EMPTY] for its layer, frames where the track shows nothing (CSP's frames with no cel).
 */
@Serializable
data class AnimationCel(val layerId: String, val frames: Int = 1) {
    init { require(frames in 1..240) { "A cel lasts 1 to 240 frames" } }
    val isEmpty: Boolean get() = layerId == EMPTY

    companion object {
        /** The layer of frames with no cel. */
        const val EMPTY = ""
    }
}

/**
 * An animation folder (CSP's animation folder with its timeline): the cels play in order at
 * [frameRate] frames per second; only the [current] cel is shown on the canvas.
 */
@Serializable
data class AnimationFolder(val frameRate: Int = 12, val cels: List<AnimationCel> = emptyList(), val current: String? = null,
    /** CSP's onion skin: neighbouring cels shown faintly while drawing; null when off. */
    val onionSkin: OnionSkin? = null,
    /** How the cels play: forward, backward, or forward then back (as Aseprite's tags do). */
    val playOrder: AnimationPlayOrder = AnimationPlayOrder.FORWARD,
    /** Named runs of cels (walk, idle…), as Aseprite's tags. */
    val tags: List<AnimationTag> = emptyList(),
    /** The tag the preview and exports play; null plays every cel. */
    val playTag: String? = null,
    /** CSP's light table: drawings pinned faintly under every cel while drawing. */
    val lightTable: LightTable = LightTable(),
    /** CSP's track labels on this folder's track. */
    val labels: List<TrackLabel> = emptyList(),
    /** CSP's Split clip: frames where a new clip starts inside a run of cels ([AnimationClips]). */
    val clipSplits: List<Int> = emptyList()) {
    init { require(frameRate in 1..60) { "1 to 60 frames per second" } }
    val totalFrames: Int get() = cels.sumOf { it.frames }
    /** The tag being played, if it still names one. */
    val activeTag: AnimationTag? get() = playTag?.let { name -> tags.firstOrNull { it.name == name } }
    /**
     * The cels in the order they play: the active tag's run in its own order, or every cel in the folder's
     * order. Ping-pong does not repeat the first and last cels at the turns.
     */
    val played: List<AnimationCel> get() {
        val tag = activeTag
        val run = if (tag == null || cels.isEmpty()) cels else cels.subList(tag.from.coerceIn(0, cels.lastIndex), tag.to.coerceIn(tag.from.coerceIn(0, cels.lastIndex), cels.lastIndex) + 1)
        return when (tag?.playOrder ?: playOrder) {
            AnimationPlayOrder.FORWARD -> run
            AnimationPlayOrder.REVERSE -> run.asReversed()
            AnimationPlayOrder.PING_PONG -> run + run.asReversed().drop(1).dropLast(1)
        }
    }
    val playedFrames: Int get() = played.sumOf { it.frames }
}

@Serializable
enum class AnimationPlayOrder { FORWARD, REVERSE, PING_PONG }

/** A named run of cels [from]..[to] (positions in the timeline, from 0) and how it plays. */
@Serializable
data class AnimationTag(val name: String, val from: Int, val to: Int, val playOrder: AnimationPlayOrder = AnimationPlayOrder.FORWARD) {
    /** This tag over cels [from]..[to] within a track of [count] cels; with no cels it stays as it is. */
    fun spanning(from: Int, to: Int, count: Int): AnimationTag {
        if (count <= 0) return this
        val start = from.coerceIn(0, count - 1)
        return copy(from = start, to = to.coerceIn(start, count - 1))
    }
}

/** CSP's colour modes for onion skin and light table layers. */
@Serializable
enum class AnimationColorMode {
    /** The drawings' own colours. */
    COLOR,
    /** The display colour combined with the drawings' colours. */
    HALF_COLOR,
    /** The drawings in grey, replaced by the display colour. */
    MONOCHROME;

    /** The display transform for [argb] in this mode; null keeps the colours. */
    fun tint(argb: Long, subArgb: Long = 0xFFFFFFFFL): LayerColorReplacement? = when (this) {
        COLOR -> null
        HALF_COLOR -> AnimationOnionSkin.tint(argb).copy(lightArgb = subArgb or 0xff000000L, strength = .5f)
        MONOCHROME -> AnimationOnionSkin.tint(argb).copy(lightArgb = subArgb or 0xff000000L)
    }
}

/**
 * CSP's Onion skin settings: how many cels before and after the current one show, the colour mode
 * with the previous ([previousArgb], blue by default) and next ([nextArgb], green) display colours,
 * and the opacity. With [specifyOpacity] the nearest cels show at [opacity] (CSP's Start) and each
 * further one [step] less; otherwise nearer cels show stronger, fading evenly from [opacity].
 */
@Serializable
data class OnionSkin(val before: Int = 1, val after: Int = 1, val opacity: Float = .35f,
    val previousArgb: Long = AnimationOnionSkin.PREVIOUS_ARGB, val nextArgb: Long = AnimationOnionSkin.NEXT_ARGB,
    val colorMode: AnimationColorMode = AnimationColorMode.MONOCHROME,
    val specifyOpacity: Boolean = false, val step: Float = .1f) {
    /** How strongly the cel [k] steps away (from 1) of [count] shows. */
    fun opacityAt(k: Int, count: Int): Float =
        if (specifyOpacity) (opacity - step * (k - 1)).coerceIn(0f, 1f) else opacity * (count - k + 1) / count

    companion object { const val MAX_CELS = 5 }
}

/**
 * How an onion-skin or light-table cel shows on the canvas: display only, never in exports, fills or
 * the eyedropper. A null [tint] keeps the drawing's own colours.
 */
data class OnionSkinCel(val opacity: Float, val tint: LayerColorReplacement?)

object AnimationOnionSkin {
    const val PREVIOUS_ARGB = 0xff2f62e0L
    const val NEXT_ARGB = 0xff23a046L
    val PREVIOUS = tint(PREVIOUS_ARGB)
    val NEXT = tint(NEXT_ARGB)

    /** Lines drawn in [argb] (made opaque), white kept white. */
    fun tint(argb: Long) = LayerColorReplacement(darkArgb = argb or 0xff000000L, lightArgb = 0xffffffffL)

    /**
     * The timeline entry being drawn on: the one at [frame] when it shows the current cel, else the
     * current cel's first entry. A cel used twice on the timeline has its neighbours at the frame shown.
     */
    fun currentEntry(animation: AnimationFolder, frame: Int?): Int =
        frame?.let { AnimationFrames.entryAt(animation, it) }?.takeIf { animation.cels[it].layerId == animation.current }
            ?: animation.cels.indexOfFirst { it.layerId == animation.current }

    /** The onion-skin cels of every visible animation folder with onion skin on, by layer id, around the cels shown at [frame]. */
    fun cels(layers: List<InkLayer>, frame: Int? = null): Map<String, OnionSkinCel> = buildMap {
        layers.forEach { folder ->
            val animation = folder.animation ?: return@forEach
            val skin = animation.onionSkin ?: return@forEach
            if (!LayerHierarchy.effectiveVisible(layers, folder)) return@forEach
            val index = currentEntry(animation, frame)
            if (index < 0) return@forEach
            val opacity = skin.opacity.takeIf { it.isFinite() }?.coerceIn(.05f, 1f) ?: return@forEach
            // Cels on the light table do not show as onion skin.
            val pinned = AnimationLightTable.registeredLayers(animation)
            fun add(count: Int, step: Int, tint: LayerColorReplacement?) {
                val n = count.coerceIn(0, OnionSkin.MAX_CELS)
                for (k in 1..n) {
                    val cel = animation.cels.getOrNull(index + step * k) ?: break
                    val layer = layers.firstOrNull { it.id == cel.layerId } ?: continue
                    if (cel.isEmpty || cel.layerId == animation.current || cel.layerId in this) continue
                    if (cel.layerId in pinned) continue
                    val shown = skin.copy(opacity = opacity).opacityAt(k, n) * layer.opacity
                    if (shown > 0f) put(cel.layerId, OnionSkinCel(shown, tint))
                }
            }
            add(skin.before, -1, skin.colorMode.tint(skin.previousArgb))
            add(skin.after, 1, skin.colorMode.tint(skin.nextArgb))
        }
    }
}

/** Display names for what animation commands create, in the user's language. */
data class AnimationNames(val folder: String = "Animation", val cel: String = "Cel")

/** Page edits for animation folders; every result is a whole new page, applied as one undo step. */
object AnimationEdits {
    /** A new animation folder above [targetId] with its first cel, which becomes the current cel. */
    fun createFolder(page: InkPage, targetId: String, names: AnimationNames): Pair<InkPage, String> {
        val target = page.layers.firstOrNull { it.id == targetId }
        val parentId = target?.let { if (it.role == LayerRole.FOLDER && it.animation == null) it.id else it.parentId }
        val folder = InkLayer(name = nextName(page, names.folder), role = LayerRole.FOLDER, parentId = parentId)
        val cel = InkLayer(name = AnimationCelNames.FIRST, parentId = folder.id)
        val position = target?.let { t -> page.layers.indexOfLast { it.id == t.id || isInside(page.layers, it, t.id) } + 1 } ?: page.layers.size
        val layers = page.layers.toMutableList().apply { addAll(position.coerceIn(0, size), listOf(folder.copy(animation = AnimationFolder(cels = listOf(AnimationCel(cel.id)), current = cel.id)), cel)) }
        return page.copy(layers = layers) to cel.id
    }

    /**
     * CSP's New animation cel: a layer named after the cel before it (1, 2, 1a), assigned at the
     * current frame, or the next frame when the current one has a cel; that frame is then shown.
     */
    fun addCel(page: InkPage, folderId: String, @Suppress("UNUSED_PARAMETER") names: AnimationNames): Pair<InkPage, String>? {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return null
        val frame = AnimationFrames.current(page)
        val occupied = AnimationFrames.entryAt(folder, frame)?.let { !folder.cels[it].isEmpty } == true
        val target = if (occupied) frame + 1 else frame
        val before = (target - 1 downTo 0).firstNotNullOfOrNull { f -> AnimationFrames.celAt(folder, f).takeUnless { it.isEmpty() } }
        val existing = page.layers.filter { it.parentId == folderId }.mapTo(hashSetOf()) { it.name }
        val after = page.layers.firstOrNull { it.id == before }?.name
        val cel = InkLayer(name = AnimationCelNames.next(existing, after), parentId = folderId)
        val lastChild = page.layers.indexOfLast { isInside(page.layers, it, folderId) }.let { if (it < 0) page.layers.indexOfFirst { l -> l.id == folderId } else it }
        val layers = page.layers.toMutableList().apply { add(lastChild + 1, cel) }
        val assigned = AnimationTrack.assign(page.copy(layers = layers), folderId, target, cel.id)
        return AnimationFrames.goTo(assigned, target) to cel.id
    }

    /**
     * New cels after the shown one, one per [rasters] entry (named [name] 1, 2, …), each [frames] long;
     * the first new cel is shown.
     */
    fun insertCels(page: InkPage, folderId: String, rasters: List<RasterTileSurfaceRef>, name: String, frames: Int = 1): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        if (rasters.isEmpty()) return page
        val made = rasters.mapIndexed { index, ref -> InkLayer(name = "$name ${index + 1}", parentId = folderId, rasterTileSurface = ref) }
        val after = folder.current?.let { current -> folder.cels.indexOfFirst { it.layerId == current } }?.takeIf { it >= 0 } ?: (folder.cels.size - 1)
        val cels = folder.cels.toMutableList().apply { addAll(after + 1, made.map { AnimationCel(it.id, frames.coerceAtLeast(1)) }) }
        val lastChild = page.layers.indexOfLast { isInside(page.layers, it, folderId) }.let { if (it < 0) page.layers.indexOfFirst { l -> l.id == folderId } else it }
        val layers = page.layers.toMutableList().apply { addAll(lastChild + 1, made) }
        return show(page.copy(layers = layers.map { if (it.id == folderId) it.copy(animation = folder.copy(cels = cels)) else it }), folderId, made.first().id)
    }

    /**
     * Shows [celId] and hides the folder's other cels, as CSP does for the current frame; with
     * [AnimationCel.EMPTY] the track shows nothing. The current frame moves to the cel's first frame
     * when it showed something else in this track.
     */
    fun show(page: InkPage, folderId: String, celId: String): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val celIds = folder.cels.mapTo(hashSetOf()) { it.layerId }
        val shown = celId.takeUnless { it == AnimationCel.EMPTY }
        val frame = page.transport.frame
        val moved = if (shown == null || frame == null || AnimationFrames.celAt(folder, frame) == shown) frame
            else folder.cels.indexOfFirst { it.layerId == shown }.takeIf { it >= 0 }?.let { AnimationFrames.startOf(folder, it) } ?: frame
        return page.copy(layers = page.layers.map { layer ->
            when {
                layer.id == folderId -> layer.copy(animation = folder.copy(current = shown))
                layer.id in celIds -> layer.copy(visible = layer.id == shown)
                else -> layer
            }
        }, transport = if (moved == frame) page.transport else page.transport.copy(frame = moved))
    }

    /** The cel shown at [frame] (0-based) of the timeline. */
    /** The cel showing at [frame] of playback, in the folder's play order. */
    fun celAt(folder: AnimationFolder, frame: Int): AnimationCel? {
        val played = folder.played
        var remaining = frame.mod(folder.playedFrames.coerceAtLeast(1))
        played.forEach { cel -> if (remaining < cel.frames) return cel; remaining -= cel.frames }
        return played.lastOrNull()
    }

    fun update(page: InkPage, folderId: String, change: (AnimationFolder) -> AnimationFolder): InkPage =
        page.copy(layers = page.layers.map { if (it.id == folderId && it.animation != null) it.copy(animation = change(it.animation)) else it })

    fun setFrames(page: InkPage, folderId: String, celId: String, frames: Int) = update(page, folderId) { folder ->
        folder.copy(cels = folder.cels.map { if (it.layerId == celId) it.copy(frames = frames.coerceIn(1, 240)) else it })
    }

    fun move(page: InkPage, folderId: String, celId: String, by: Int) = update(page, folderId) { folder ->
        val index = folder.cels.indexOfFirst { it.layerId == celId }
        val target = (index + by).coerceIn(0, folder.cels.size - 1)
        if (index < 0 || target == index) folder else folder.copy(cels = folder.cels.toMutableList().apply { add(target, removeAt(index)) })
    }

    /** Takes a cel off the timeline; its layer stays in the folder, shown. */
    fun removeFromTimeline(page: InkPage, folderId: String, celId: String): InkPage = update(page, folderId) { folder ->
        val cels = folder.cels.filterNot { it.layerId == celId }
        folder.copy(cels = cels, current = folder.current.takeIf { it != celId } ?: cels.firstOrNull()?.layerId)
    }.let { updated -> updated.copy(layers = updated.layers.map { if (it.id == celId) it.copy(visible = true) else it }) }

    // By position in the timeline: a linked cel (the same drawing more than once) has one entry per place.
    fun setFramesAt(page: InkPage, folderId: String, index: Int, frames: Int) = update(page, folderId) { folder ->
        folder.copy(cels = folder.cels.mapIndexed { i, cel -> if (i == index) cel.copy(frames = frames.coerceIn(1, 240)) else cel })
    }

    fun moveAt(page: InkPage, folderId: String, index: Int, by: Int) = update(page, folderId) { folder ->
        val target = (index + by).coerceIn(0, folder.cels.size - 1)
        if (index !in folder.cels.indices || target == index) folder else folder.copy(cels = folder.cels.toMutableList().apply { add(target, removeAt(index)) })
    }

    /** The cel at [index] linked again right after it: the same drawing shows twice, and editing one edits both. */
    fun linkAt(page: InkPage, folderId: String, index: Int) = update(page, folderId) { folder ->
        if (index !in folder.cels.indices) folder else folder.copy(cels = folder.cels.toMutableList().apply { add(index + 1, folder.cels[index]) })
    }

    /** Takes the entry at [index] off the timeline; a drawing no longer on it stays in the folder, shown. */
    fun removeAt(page: InkPage, folderId: String, index: Int): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val removed = folder.cels.getOrNull(index) ?: return page
        val cels = folder.cels.filterIndexed { i, _ -> i != index }
        val gone = cels.none { it.layerId == removed.layerId }
        val updated = update(page, folderId) { it.copy(cels = cels, current = it.current.takeIf { c -> c != removed.layerId || !gone } ?: cels.firstOrNull()?.layerId) }
        return if (gone) updated.copy(layers = updated.layers.map { if (it.id == removed.layerId) it.copy(visible = true) else it }) else updated
    }

    /** ED-22: the animation folder and everything in it, as a page for an animation material. */
    fun subtree(page: InkPage, folderId: String): InkPage {
        val folder = requireNotNull(page.layers.firstOrNull { it.id == folderId && it.animation != null }) { "Choose an animation folder" }
        val layers = page.layers.filter { it.id == folderId || isInside(page.layers, it, folderId) }.map { if (it.id == folder.id) it.copy(parentId = null) else it }
        val ids = layers.mapTo(hashSetOf()) { it.id }
        return InkPage(id = UUID.randomUUID().toString(), title = folder.name, width = page.width, height = page.height, dpi = page.dpi,
            layers = layers, elements = page.elements.filter { it.layerId in ids })
    }

    /**
     * [folder]'s timeline, current cel and light table with each layer id changed by [id]; what [id]
     * gives no layer for is dropped. Blank cels stay.
     */
    fun remapped(folder: AnimationFolder, id: (String) -> String?): AnimationFolder = folder.copy(
        cels = folder.cels.mapNotNull { cel -> if (cel.isEmpty) cel else id(cel.layerId)?.let { cel.copy(layerId = it) } },
        current = folder.current?.let(id),
        lightTable = folder.lightTable.normalized().let { table ->
            fun List<LightTableLayer>.placed() = mapNotNull { entry -> entry.layerId?.let { old -> id(old)?.let { entry.copy(layerId = it) } } ?: entry.takeIf { it.layerId == null } }
            table.copy(general = table.general.placed(), perCel = table.perCel.mapNotNull { (cel, list) -> id(cel)?.let { it to list.placed() } }.toMap())
        })

    /** Places an animation material's folder on [page], above everything, with new IDs. */
    fun place(page: InkPage, template: InkPage): InkPage {
        val ids = template.layers.associate { it.id to UUID.randomUUID().toString() }
        val layers = template.layers.map { layer ->
            layer.copy(id = ids.getValue(layer.id), parentId = layer.parentId?.let(ids::get),
                animation = layer.animation?.let { remapped(it, ids::get) })
        }
        val elements = template.elements.mapNotNull { element -> ids[element.layerId]?.let { MaterialStore.withLayer(element, it) } }
        return page.copy(layers = page.layers + layers, elements = page.elements + elements)
    }

    internal fun isInside(layers: List<InkLayer>, layer: InkLayer, folderId: String): Boolean {
        var parent = layer.parentId
        while (parent != null) { if (parent == folderId) return true; parent = layers.firstOrNull { it.id == parent }?.parentId }
        return false
    }

    private fun nextName(page: InkPage, base: String): String {
        val names = page.layers.mapTo(hashSetOf()) { it.name }
        return generateSequence(1) { it + 1 }.map { "$base $it" }.first { it !in names }
    }
}
