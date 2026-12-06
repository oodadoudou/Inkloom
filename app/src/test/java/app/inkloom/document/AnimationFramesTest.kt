package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationFramesTest {
    /** Folder "f" with cels named as their ids, [cels] as (layer, frames), the first shown. */
    private fun page(vararg cels: Pair<String, Int>, extra: List<String> = emptyList()): InkPage {
        val ids = cels.map { it.first }.filter { it.isNotEmpty() }.distinct() + extra
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = cels.map { (id, n) -> AnimationCel(id, n) }, current = cels.first().first))
        return InkPage(layers = listOf(folder) + ids.map { InkLayer(id = it, name = it, parentId = "f", visible = it == cels.first().first) })
    }

    private fun InkPage.track() = layers.first { it.id == "f" }.animation!!.cels.map { it.layerId to it.frames }
    private fun InkPage.shown() = layers.filter { it.parentId == "f" && it.visible }.map { it.id }

    @Test fun aBlockDraggedToAnotherFrameLeavesEmptyFramesAndReplacesWhatWasThere() {
        val start = page("1" to 2, "2" to 2, "3" to 1)
        val moved = AnimationTrack.move(start, "f", 0, 3)
        assertEquals(listOf("" to 2, "2" to 1, "1" to 2), moved.track())
        // Alt + drag keeps the original.
        assertEquals(listOf("1" to 2, "2" to 2, "3" to 1, "" to 1, "1" to 2), AnimationTrack.move(start, "f", 0, 6, copy = true).track())
    }

    @Test fun draggingTheEndHoldsACelLongerOverTheNextOrShorterLeavingEmptyFrames() {
        val start = page("1" to 2, "2" to 2)
        assertEquals(listOf("1" to 3, "2" to 1), AnimationTrack.stretch(start, "f", 0, 3).track())
        assertEquals(listOf("1" to 1, "" to 1, "2" to 2), AnimationTrack.stretch(start, "f", 0, 1).track())
    }

    @Test fun aRemovedCelLeavesAnEmptyFrameThatShowsNothingAndCannotBeDrawnOn() {
        val removed = AnimationTrack.remove(page("1" to 1, "2" to 1, "3" to 1), "f", 1)
        assertEquals(listOf("1" to 1, "" to 1, "3" to 1), removed.track())
        val onEmpty = AnimationFrames.goTo(removed, 1)
        assertTrue(onEmpty.shown().isEmpty())
        assertNull(onEmpty.layers.first { it.id == "f" }.animation!!.current)
        assertEquals(LayerEditingTarget.Rejection.HIDDEN, LayerEditingTarget.rejection(onEmpty.layers, "1"))
        // Exports and the page clock keep the empty frame, so the motion keeps its timing.
        assertEquals(listOf("1", "", "3"), (0..2).map { AnimationClock.stateAt(removed, AnimationClock.WHOLE_PAGE, it).cels.getValue("f") })
    }

    @Test fun assignCelToFrameStartsACelThatHoldsToTheNextOne() {
        val start = page("1" to 4, extra = listOf("2"))
        assertEquals(listOf("1" to 2, "2" to 2), AnimationTrack.assign(start, "f", 2, "2").track())
        assertEquals(listOf("1" to 4, "" to 2, "2" to 1), AnimationTrack.assign(start, "f", 6, "2").track())
    }

    @Test fun assignMultipleCelsFillsFromTheFrameWithGapsRepeatsAndUpToTheEnd() {
        val start = page("1" to 1, extra = listOf("2", "3"))
        val twice = AnimationTrack.assignMultiple(start, "f", 1, listOf("2", "3"), framesEach = 2, repeats = 2, gap = 1)
        assertEquals(listOf("1" to 1, "2" to 2, "" to 1, "3" to 2, "" to 1, "2" to 2, "" to 1, "3" to 2), twice.track())
        val toEnd = AnimationTrack.assignMultiple(page("1" to 6, extra = listOf("2")), "f", 0, listOf("1", "2"), framesEach = 2, until = 5)
        assertEquals(listOf("1" to 2, "2" to 2, "1" to 2), toEnd.track())
    }

    @Test fun newCelsAreNamedByTheStandardScheme() {
        assertEquals("1", AnimationCelNames.next(emptySet(), null))
        assertEquals("2", AnimationCelNames.next(setOf("1"), "1"))
        assertEquals("1a", AnimationCelNames.next(setOf("1", "2"), "1"))
        assertEquals("1b", AnimationCelNames.next(setOf("1", "1a", "2"), "1a"))
        assertEquals("B", AnimationCelNames.next(setOf("A"), "A"))
        assertEquals("Cel 4", AnimationCelNames.next(setOf("Cel 3"), "Cel 3"))
    }

    @Test fun newAnimationCelGoesToTheNextFrameAfterTheCurrentCelAndShows() {
        val (made, id) = AnimationEdits.addCel(page("1" to 1, "2" to 1), "f", AnimationNames())!!
        assertEquals("1a", made.layers.first { it.id == id }.name)
        assertEquals(listOf("1" to 1, id to 1), made.track())
        assertEquals(listOf(id), made.shown())
        assertEquals(1, AnimationFrames.current(made))
    }

    @Test fun renameInTimelineOrderNumbersCelsAndOrdersTheLayerPalette() {
        // Layer palette order b, a, c (from the bottom); the timeline shows c, then a.
        val start = page("c" to 1, "a" to 1, "c" to 1, extra = listOf("b")).let { it.copy(layers = listOf(it.layers[0]) + it.layers.drop(1).reversed()) }
        val renamed = AnimationCelNames.renameInTimelineOrder(start, "f")
        val children = renamed.layers.filter { it.parentId == "f" }
        assertEquals(listOf("c", "a", "b"), children.map { it.id })
        assertEquals(listOf("1", "2", "3"), children.map { it.name })
    }

    @Test fun aLayerAddedInsideTheFolderBecomesACelAndUndoesWithTheLayer() {
        val start = page("1" to 2)
        val edit = requireNotNull(LayerInsertionEdit.create(start, "1", folder = false, id = "new"))
        val added = requireNotNull(edit.apply(start))
        // The current frame holds cel 1, so the new cel takes the next frame.
        assertEquals(listOf("1" to 1, "new" to 1), added.track())
        assertEquals(listOf("new"), added.shown())
        assertEquals(start, edit.apply(added, undo = true))
    }

    @Test fun playbackRunsTheStartToEndRangeAndStopsWithoutLoopPlay() {
        val start = page("1" to 3, "2" to 3)
        val ranged = AnimationFrames.setEnd(AnimationFrames.setStart(start, 1), 3)
        assertEquals(listOf(2, 3, 1), listOf(1, 2, 3).map { AnimationFrames.nextPlayed(ranged, it) })
        assertNull(AnimationFrames.nextPlayed(AnimationFrames.toggleLoop(ranged), 3))
        assertEquals(1, AnimationFrames.current(AnimationFrames.goToStart(ranged)))
        assertEquals(5, AnimationFrames.current(AnimationFrames.step(AnimationFrames.goToEnd(start), 1)))
        assertEquals(listOf("2"), AnimationFrames.goTo(start, 4).shown())
    }

    @Test fun anOldPageWithoutTransportPlaysAsBefore() {
        val old = page("1" to 2, "2" to 1)
        assertTrue(old.transport.loop)
        assertEquals(listOf("1", "1", "2", "1"), (0..3).map { AnimationClock.stateAt(old, "f", it).cels.getValue("f") })
        assertEquals(0, AnimationFrames.current(old))
        assertFalse(AnimationFrames.goTo(old, 2).shown().contains("1"))
    }
}
