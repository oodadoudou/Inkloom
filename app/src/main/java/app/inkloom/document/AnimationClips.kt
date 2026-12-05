package app.inkloom.document

/**
 * CSP's clips on an animation folder's track: a clip is a run of frames with cels, ended by frames
 * with none or by Split clip. Merge clips joins a clip with the next one on its track, the last cel
 * of the first holding over the empty frames between them; Split clip cuts a clip at a frame, the
 * cel held there becoming two (the same drawing before and from that frame).
 */
object AnimationClips {
    /** The clips of [folder] in frame order. */
    fun clips(folder: AnimationFolder): List<IntRange> {
        val splits = folder.clipSplits.toHashSet()
        val out = mutableListOf<IntRange>()
        var start = -1
        var frame = 0
        folder.cels.forEach { cel ->
            repeat(cel.frames) {
                if (start >= 0 && (cel.isEmpty || frame in splits)) { out += start until frame; start = -1 }
                if (!cel.isEmpty && start < 0) start = frame
                frame++
            }
        }
        if (start >= 0) out += start until frame
        return out
    }

    fun clipAt(folder: AnimationFolder, frame: Int): IntRange? = clips(folder).firstOrNull { frame in it }

    /** CSP's Split clip at [frame]: the clip holding it ends before it and a new one starts there. */
    fun split(page: InkPage, folderId: String, frame: Int): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val clip = clipAt(folder, frame) ?: return page
        if (frame == clip.first) return page
        val index = AnimationFrames.entryAt(folder, frame) ?: return page
        val start = AnimationFrames.startOf(folder, index)
        val cels = if (start == frame) folder.cels else folder.cels.toMutableList().apply {
            val cel = this[index]
            this[index] = cel.copy(frames = frame - start)
            add(index + 1, cel.copy(frames = cel.frames - (frame - start)))
        }
        return AnimationEdits.update(page, folderId) { it.copy(cels = cels, clipSplits = live(it.copy(cels = cels), it.clipSplits + frame)) }
    }

    /** CSP's Merge clips: the clip at [frame] and the next clip on the track become one. */
    fun merge(page: InkPage, folderId: String, frame: Int): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val all = clips(folder)
        val first = all.firstOrNull { frame in it } ?: return page
        val second = all.firstOrNull { it.first > first.last } ?: return page
        val gap = second.first - first.last - 1
        val held = if (gap == 0) page else {
            val last = AnimationTrack.blocks(folder).last { it.start <= first.last }
            AnimationTrack.stretch(page, folderId, last.index, last.cel.frames + gap)
        }
        return AnimationEdits.update(held, folderId) { it.copy(clipSplits = live(it, it.clipSplits - second.first)) }
    }

    internal fun liveSplits(folder: AnimationFolder, splits: List<Int>): List<Int> = live(folder, splits)

    /** Only splits inside a run of cels mean anything; the others are dropped. */
    private fun live(folder: AnimationFolder, splits: List<Int>): List<Int> = splits.distinct().sorted().filter { at ->
        at > 0 && AnimationFrames.celAt(folder, at) != AnimationCel.EMPTY && AnimationFrames.celAt(folder, at - 1) != AnimationCel.EMPTY
    }

    /** The marker of a cel assigned by name only, as a clip pasted from another track carries it until its layer is made. */
    private const val PENDING = "\u0001"

    fun pending(name: String): String = PENDING + name

    /** The name a pending cel stands for, or null for a cel with a layer. */
    fun pendingName(layerId: String): String? = layerId.takeIf { it.startsWith(PENDING) }?.drop(PENDING.length)

    /**
     * A copied clip of [layerId] pasted on [folderId]'s track keeps its cel: the folder's layer of the
     * same name when there is one, else the name alone (shown, with nothing drawn) until Create all
     * corresponding cels makes it.
     */
    fun pastedCel(page: InkPage, folderId: String, layerId: String): String {
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return layerId
        if (layer.parentId == folderId) return layerId
        return page.layers.firstOrNull { it.parentId == folderId && it.name == layer.name }?.id ?: pending(layer.name)
    }

    /**
     * CSP's Create all corresponding cels: every cel on [folderId]'s track that has no layer in the
     * folder gets an empty one of its name; a name the folder already has is not made again. A cel
     * whose layer was deleted gets the next cel name.
     */
    fun createCorrespondingCels(page: InkPage, folderId: String): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val children = page.layers.filter { it.parentId == folderId }
        val ids = children.mapTo(hashSetOf()) { it.id }
        val byName = children.associateBy { it.name }.toMutableMap()
        val made = mutableListOf<InkLayer>()
        val resolved = mutableMapOf<String, String>()
        folder.cels.map { it.layerId }.filter { it != AnimationCel.EMPTY && it !in ids }.distinct().forEach { id ->
            val name = pendingName(id) ?: page.layers.firstOrNull { it.id == id }?.name ?: AnimationCelNames.next(byName.keys, null)
            val layer = byName[name] ?: InkLayer(name = name, parentId = folderId).also { made += it; byName[name] = it }
            resolved[id] = layer.id
        }
        if (resolved.isEmpty()) return page
        val cels = folder.cels.map { cel -> resolved[cel.layerId]?.let { cel.copy(layerId = it) } ?: cel }
        val lastChild = page.layers.indexOfLast { AnimationEdits.isInside(page.layers, it, folderId) }
            .let { if (it < 0) page.layers.indexOfFirst { l -> l.id == folderId } else it }
        val layers = page.layers.toMutableList().apply { addAll(lastChild + 1, made) }
            .map { if (it.id == folderId) it.copy(animation = folder.copy(cels = cels)) else it }
        return AnimationFrames.goTo(page.copy(layers = layers), AnimationFrames.current(page))
    }
}
