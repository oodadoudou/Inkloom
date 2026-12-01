package app.inkloom.document

/** One frame of a timesheet column: the drawing shown, and whether its cel starts there ([key]) or holds. */
data class SheetCell(val layerId: String, val key: Boolean)

/**
 * CSP's timesheet (a Japanese exposure sheet): a row per frame and a column per animation folder.
 * A column is the folder's cels in timeline order, a cel lasting its frame count; writing a drawing
 * at a frame starts a cel there and the previous one stops. Every edit rewrites the folder's cel
 * durations, so the timeline and the sheet always show the same thing.
 */
object Timesheet {
    /** Empty rows shown after the longest track, to write new frames into. */
    const val EXTRA_ROWS = 12
    private const val MAX_CEL = 240

    /** A cel while it is edited: it may run longer than a cel can last until it is split again. */
    private data class Run(val layerId: String, val frames: Int)

    /** The columns: every animation folder on the page, in layer order. */
    fun tracks(page: InkPage): List<InkLayer> = AnimationClock.folders(page)

    /** The drawings a track can show: the folder's own layers, numbered from 1 in layer order. */
    fun drawings(page: InkPage, folderId: String): List<InkLayer> = page.layers.filter { it.parentId == folderId }

    /** The drawing's number in its track, from 1; null when it is not one of the folder's layers. */
    fun number(page: InkPage, folderId: String, layerId: String): Int? =
        drawings(page, folderId).indexOfFirst { it.id == layerId }.takeIf { it >= 0 }?.plus(1)

    /** The track's frames: one cell per frame, a key where each cel starts. */
    fun column(folder: AnimationFolder): List<SheetCell> = folder.cels.flatMap { cel -> List(cel.frames) { SheetCell(cel.layerId, it == 0) } }

    /** Rows the sheet shows: the longest track or the page clock's length, plus room to add frames. */
    fun rows(page: InkPage): Int {
        val longest = tracks(page).maxOfOrNull { it.animation?.totalFrames ?: 0 } ?: 0
        return (maxOf(longest, page.timeline?.frames ?: 0) + EXTRA_ROWS).coerceAtMost(AnimationClock.MAX_FRAMES)
    }

    /**
     * Shows [layerId] from [frame] until the next key. Past the end the last cel holds up to it; an
     * empty track starts with this drawing and holds it to [frame].
     */
    fun assign(page: InkPage, folderId: String, frame: Int, layerId: String): InkPage = edit(page, folderId) { runs ->
        val at = frame.coerceIn(0, AnimationClock.MAX_FRAMES - 1)
        val total = runs.sumOf { it.frames }
        when {
            runs.isEmpty() -> listOf(Run(layerId, at + 1))
            at >= total -> runs.dropLast(1) + runs.last().copy(frames = runs.last().frames + at - total) + Run(layerId, 1)
            else -> {
                val (index, offset) = locate(runs, at)
                if (offset == 0) runs.mapIndexed { i, run -> if (i == index) run.copy(layerId = layerId) else run }
                else runs.take(index) + runs[index].copy(frames = offset) + Run(layerId, runs[index].frames - offset) + runs.drop(index + 1)
            }
        }
    }

    /** A key at [frame] becomes a hold: the cel before it carries on. Holds and the first frame stay as they are. */
    fun hold(page: InkPage, folderId: String, frame: Int): InkPage = edit(page, folderId) { runs ->
        if (frame <= 0 || frame >= runs.sumOf { it.frames }) return@edit runs
        val (index, offset) = locate(runs, frame)
        if (offset != 0 || index == 0) runs
        else runs.take(index - 1) + runs[index - 1].copy(frames = runs[index - 1].frames + runs[index].frames) + runs.drop(index + 1)
    }

    /** One more frame of whatever shows at [frame] (the last cel, past the end). */
    fun insertFrame(page: InkPage, folderId: String, frame: Int, labels: Boolean = false): InkPage = edit(page, folderId) { runs ->
        if (runs.isEmpty()) return@edit runs
        val index = if (frame >= runs.sumOf { it.frames }) runs.lastIndex else locate(runs, frame.coerceAtLeast(0)).first
        runs.mapIndexed { i, run -> if (i == index) run.copy(frames = run.frames + 1) else run }
    }.let { if (labels && it !== page) AnimationLabels.shiftTrackLabels(it, folderId, frame + 1, 1) else it }

    /** Removes the frame [frame]; a cel with no frames left goes off the timeline. */
    fun deleteFrame(page: InkPage, folderId: String, frame: Int, labels: Boolean = false): InkPage = edit(page, folderId) { runs ->
        if (frame < 0 || frame >= runs.sumOf { it.frames }) return@edit runs
        val index = locate(runs, frame).first
        if (runs[index].frames > 1) runs.mapIndexed { i, run -> if (i == index) run.copy(frames = run.frames - 1) else run }
        else runs.filterIndexed { i, _ -> i != index }
    }.let { if (labels && it !== page) AnimationLabels.shiftTrackLabels(it, folderId, frame + 1, -1) else it }

    /** The track rewritten from [cells], as an imported sheet gives them; the first cell always starts a cel. */
    fun setColumn(page: InkPage, folderId: String, cells: List<SheetCell>): InkPage = edit(page, folderId) {
        cells.take(AnimationClock.MAX_FRAMES).fold(emptyList()) { runs, cell ->
            if (cell.key || runs.isEmpty()) runs + Run(cell.layerId, 1) else runs.dropLast(1) + runs.last().copy(frames = runs.last().frames + 1)
        }
    }

    /** The page as the clock shows it at [frame]: every animation folder on its cel for that frame. */
    fun showFrame(page: InkPage, frame: Int): InkPage =
        AnimationClock.stateAt(page, AnimationClock.WHOLE_PAGE, frame).cels.entries
            .fold(page) { current, (folderId, celId) -> AnimationEdits.show(current, folderId, celId) }

    /** The run holding [frame] (inside the track) and how far into it the frame is. */
    private fun locate(runs: List<Run>, frame: Int): Pair<Int, Int> {
        var start = 0
        runs.forEachIndexed { index, run -> if (frame < start + run.frames) return index to frame - start; start += run.frames }
        return runs.lastIndex to (runs.lastOrNull()?.frames ?: 1) - 1
    }

    /** Runs as cels; a run longer than a cel may last becomes linked cels of the same drawing. */
    private fun cels(runs: List<Run>): List<AnimationCel> = runs.filter { it.frames > 0 }.flatMap { run ->
        List((run.frames + MAX_CEL - 1) / MAX_CEL) { i -> AnimationCel(run.layerId, minOf(MAX_CEL, run.frames - i * MAX_CEL)) }
    }

    /**
     * Applies [change] to the cels of [folderId]. The shown cel stays when it is still on the
     * timeline; drawings taken off it are shown again, as removing a cel from the timeline does.
     */
    private fun edit(page: InkPage, folderId: String, change: (List<Run>) -> List<Run>): InkPage {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return page
        val cels = cels(change(folder.cels.map { Run(it.layerId, it.frames) }))
        if (cels == folder.cels) return page
        val ids = cels.mapTo(hashSetOf()) { it.layerId }
        val gone = folder.cels.map { it.layerId }.filterTo(hashSetOf()) { it !in ids }
        val current = folder.current?.takeIf { it in ids } ?: cels.firstOrNull()?.layerId
        val updated = AnimationEdits.update(page, folderId) { it.copy(cels = cels, current = current) }
            .let { p -> p.copy(layers = p.layers.map { if (it.id in gone) it.copy(visible = true) else it }) }
        return current?.let { AnimationEdits.show(updated, folderId, it) } ?: updated
    }
}
