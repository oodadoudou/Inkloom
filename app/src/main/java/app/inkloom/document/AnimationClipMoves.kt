package app.inkloom.document

/**
 * CSP's clips moved and trimmed on their track: a drag on a clip moves all its cels (overwriting
 * the frames it lands on), a drag on either end holds the end cel longer or cuts frames off. The
 * clip's own split points go with it, so it stays a clip of its own beside its neighbours.
 */
object AnimationClipMoves {
    fun move(page: InkPage, folderId: String, clip: IntRange, by: Int): InkPage {
        val shift = by.coerceIn(-clip.first, AnimationClock.MAX_FRAMES - 1 - clip.last)
        if (shift == 0) return page
        val moved = AnimationTrack.shiftFrames(page, folderId, clip, shift)
        return resplit(moved, folderId, clip, (clip.first + shift)..(clip.last + shift)) { at -> if (at in clip) at + shift else at }
    }

    /** [startBy] moves the clip's first frame (positive later), [endBy] its last (positive later); a clip keeps at least one frame. */
    fun trim(page: InkPage, folderId: String, clip: IntRange, startBy: Int, endBy: Int): InkPage {
        val length = clip.last - clip.first + 1
        val start = startBy.coerceIn(-clip.first, length - 1)
        val end = endBy.coerceIn(-(length - 1 - start.coerceAtLeast(0)), AnimationClock.MAX_FRAMES - 1 - clip.last)
        if (start == 0 && end == 0) return page
        val trimmed = AnimationTrack.trimFrames(page, folderId, clip, start, end)
        val kept = (clip.first + start)..(clip.last + end)
        return resplit(trimmed, folderId, clip, kept) { at -> if (at == clip.first) kept.first else at }
    }

    /** Split points moved by [moved], and the clip's new start and end kept as split points. */
    private fun resplit(page: InkPage, folderId: String, before: IntRange, after: IntRange, moved: (Int) -> Int): InkPage =
        AnimationEdits.update(page, folderId) { folder ->
            // The clip's own splits go with it; others it now covers would cut it and are dropped.
            val own = folder.clipSplits.filter { it in before }.map(moved)
            val others = folder.clipSplits.filterNot { it in before || it in after.first + 1..after.last }
            val splits = own + others + after.first + (after.last + 1)
            folder.copy(clipSplits = AnimationClips.liveSplits(folder, splits))
        }
}
