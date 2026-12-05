package app.inkloom.document

/**
 * CSP's Edit track: assigned cels are blocks on a row of frames. A block moves or is copied to
 * another frame (overwriting what was there), is held longer or shorter by its end, and is
 * removed leaving empty frames; a cel is assigned to a frame, or several from a frame on.
 * Every edit then shows the current frame again, so the canvas shows what the timeline says.
 */
object AnimationTrack {
    private const val MAX_CEL = 240
    private const val NO_BLOCK = -1

    /** One frame: the layer it shows and which block it belongs to ([NO_BLOCK] for no cel). */
    private data class Slot(val layerId: String, val block: Int) {
        companion object { val EMPTY = Slot(AnimationCel.EMPTY, NO_BLOCK) }
    }

    /** The blocks of [folder]: each non-empty timeline entry with its first frame. */
    data class Block(val index: Int, val start: Int, val cel: AnimationCel)

    fun blocks(folder: AnimationFolder): List<Block> {
        var start = 0
        return folder.cels.mapIndexedNotNull { index, cel -> Block(index, start, cel).also { start += cel.frames }.takeUnless { cel.isEmpty } }
    }

    /** Takes the block at [index] off the timeline; its frames stay, showing nothing. */
    fun remove(page: InkPage, folderId: String, index: Int): InkPage = edit(page, folderId) { slots, _ ->
        span(this, index)?.forEach { slots[it] = Slot.EMPTY }
    }

    /** Drags the block at [index] to start at [frame]; with [copy] (CSP's Alt + drag, or Copy and Paste) the original stays. */
    fun move(page: InkPage, folderId: String, index: Int, frame: Int, copy: Boolean = false, labels: Boolean = false): InkPage {
        val from = page.layers.firstOrNull { it.id == folderId }?.animation?.let { span(it, index) }
        val moved = edit(page, folderId) { slots, next ->
            val span = span(this, index) ?: return@edit
            val layerId = slots[span.first].layerId
            if (!copy) span.forEach { slots[it] = Slot.EMPTY }
            write(slots, frame, span.count(), Slot(layerId, next()))
        }
        // CSP's Link clip operations with track labels: the block's labels go with it.
        return if (labels && !copy && from != null && moved !== page) AnimationLabels.moveTrackLabels(moved, folderId, from, frame - from.first) else moved
    }

    /** Puts a copied block of [layerId], [frames] long, at [frame]. */
    fun paste(page: InkPage, folderId: String, frame: Int, layerId: String, frames: Int): InkPage = edit(page, folderId) { slots, next ->
        write(slots, frame, frames, Slot(layerId, next()))
    }

    /** Drags the end of the block at [index] so it lasts [frames]: longer covers the frames after it, shorter leaves them empty. */
    fun stretch(page: InkPage, folderId: String, index: Int, frames: Int): InkPage = edit(page, folderId) { slots, _ ->
        val span = span(this, index) ?: return@edit
        val slot = slots[span.first]
        val length = frames.coerceIn(1, AnimationClock.MAX_FRAMES - span.first)
        span.drop(length).forEach { slots[it] = Slot.EMPTY }
        write(slots, span.first, length, slot)
    }

    /**
     * CSP's Assign cel to frame: on an empty frame the cel shows for that frame; on a frame with a
     * cel it starts there and holds until the next cel, as a new key in a timesheet does.
     */
    fun assign(page: InkPage, folderId: String, frame: Int, layerId: String): InkPage = edit(page, folderId) { slots, next ->
        val at = frame.coerceIn(0, AnimationClock.MAX_FRAMES - 1)
        val slot = Slot(layerId, next())
        val held = slots.getOrNull(at)?.block?.takeIf { it != NO_BLOCK }
        if (held == null) write(slots, at, 1, slot)
        else { var f = at; while (f < slots.size && slots[f].block == held) { slots[f] = slot; f++ } }
    }

    /**
     * CSP's Assign multiple cels: from [frame] on, each of [layerIds] for [framesEach] frames with
     * [gap] empty frames after it, the run repeated [repeats] times, or up to [until] (inclusive)
     * when given. Frames it reaches are replaced; frames after it keep their cels.
     */
    fun assignMultiple(page: InkPage, folderId: String, frame: Int, layerIds: List<String>, framesEach: Int,
                       repeats: Int = 1, gap: Int = 0, until: Int? = null): InkPage = edit(page, folderId) { slots, next ->
        if (layerIds.isEmpty()) return@edit
        val each = framesEach.coerceIn(1, MAX_CEL)
        val space = gap.coerceIn(0, MAX_CEL)
        val last = (until ?: Int.MAX_VALUE).coerceAtMost(AnimationClock.MAX_FRAMES - 1)
        var at = frame.coerceAtLeast(0)
        var round = 0
        // Empty frames go between cels, never after the last one.
        var pending = 0
        while (at <= last && (until != null || round < repeats.coerceAtLeast(1))) {
            for (layerId in layerIds) {
                if (pending > 0) { write(slots, at, minOf(pending, last - at + 1).coerceAtLeast(0), Slot.EMPTY); at += pending }
                if (at > last) break
                write(slots, at, minOf(each, last - at + 1), Slot(layerId, next()))
                at += each
                pending = space
            }
            round++
        }
    }

    /** CSP's clip drag: the frames of [clip] move by [by] frames, overwriting what was there; the frames left behind show nothing. */
    internal fun shiftFrames(page: InkPage, folderId: String, clip: IntRange, by: Int): InkPage = edit(page, folderId) { slots, _ ->
        val moved = clip.map { slots.getOrElse(it) { Slot.EMPTY } }
        clip.forEach { if (it < slots.size) slots[it] = Slot.EMPTY }
        moved.forEachIndexed { i, slot -> write(slots, clip.first + by + i, 1, slot) }
    }

    /**
     * CSP's clip end drags: [startBy] frames off the clip's start (negative holds its first cel from
     * earlier) and [endBy] frames onto its end (negative leaves its last frames empty).
     */
    internal fun trimFrames(page: InkPage, folderId: String, clip: IntRange, startBy: Int, endBy: Int): InkPage = edit(page, folderId) { slots, _ ->
        val first = slots.getOrElse(clip.first) { Slot.EMPTY }
        val last = slots.getOrElse(clip.last) { Slot.EMPTY }
        if (startBy > 0) (clip.first until clip.first + startBy).forEach { if (it < slots.size) slots[it] = Slot.EMPTY }
        if (startBy < 0) write(slots, clip.first + startBy, -startBy, first)
        if (endBy < 0) (clip.last + 1 + endBy..clip.last).forEach { if (it < slots.size) slots[it] = Slot.EMPTY }
        if (endBy > 0) write(slots, clip.last + 1, endBy, last)
    }

    /** The frames of the block at timeline entry [index], or null when it is not a block. */
    private fun span(folder: AnimationFolder, index: Int): IntRange? {
        val cel = folder.cels.getOrNull(index)?.takeUnless { it.isEmpty } ?: return null
        val start = AnimationFrames.startOf(folder, index)
        return start until start + cel.frames
    }

    private fun write(slots: MutableList<Slot>, from: Int, count: Int, slot: Slot) {
        val end = (from + count).coerceAtMost(AnimationClock.MAX_FRAMES)
        while (slots.size < end) slots += Slot.EMPTY
        for (f in from until end) slots[f] = slot
    }

    private fun slots(folder: AnimationFolder): MutableList<Slot> {
        var block = 0
        return folder.cels.flatMapTo(mutableListOf()) { cel ->
            val slot = if (cel.isEmpty) Slot.EMPTY else Slot(cel.layerId, block++)
            List(cel.frames) { slot }
        }
    }

    /** Frames back to timeline entries; a block longer than a cel may last becomes linked cels of the same drawing. */
    private fun cels(slots: List<Slot>): List<AnimationCel> = buildList {
        var i = 0
        while (i < slots.size) {
            var end = i
            while (end + 1 < slots.size && slots[end + 1] == slots[i]) end++
            var left = end - i + 1
            while (left > 0) { val n = minOf(MAX_CEL, left); add(AnimationCel(slots[i].layerId, n)); left -= n }
            i = end + 1
        }
    }

    /**
     * Applies [change] to [folderId]'s frames. Drawings no longer on the timeline hide, as CSP shows
     * only assigned cels, and the current frame is shown again.
     */
    private fun edit(page: InkPage, folderId: String, change: AnimationFolder.(MutableList<Slot>, () -> Int) -> Unit): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val slots = slots(folder)
        var nextBlock = slots.size + 1
        folder.change(slots) { nextBlock++ }
        val cels = cels(slots)
        if (cels == folder.cels) return page
        val kept = cels.mapTo(hashSetOf()) { it.layerId }
        val gone = folder.cels.map { it.layerId }.filterTo(hashSetOf()) { it !in kept && it != AnimationCel.EMPTY }
        val updated = AnimationEdits.update(page, folderId) { it.copy(cels = cels, current = it.current?.takeIf { id -> id in kept }) }
        val hidden = updated.copy(layers = updated.layers.map { if (it.id in gone) it.copy(visible = false) else it })
        return AnimationFrames.goTo(hidden, AnimationFrames.current(page))
    }
}
