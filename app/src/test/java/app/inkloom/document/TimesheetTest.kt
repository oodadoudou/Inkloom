package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimesheetTest {
    /** An animation folder "A" with drawings a1..a3 and the given cels. */
    private fun page(vararg cels: Pair<String, Int>, extra: List<InkLayer> = emptyList()): InkPage {
        val folder = InkLayer(id = "A", name = "A", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = cels.map { AnimationCel(it.first, it.second) }, current = cels.firstOrNull()?.first))
        val drawings = listOf("a1", "a2", "a3").map { InkLayer(id = it, name = "Cel ${it.last()}", parentId = "A") }
        return InkPage(layers = listOf(folder) + drawings + extra)
    }
    private fun cels(page: InkPage) = page.layers.first { it.id == "A" }.animation!!.cels.map { it.layerId to it.frames }

    @Test fun aColumnHasAKeyWhereEachCelStarts() {
        val column = Timesheet.column(page("a1" to 2, "a2" to 1).layers.first().animation!!)
        assertEquals(listOf(SheetCell("a1", true), SheetCell("a1", false), SheetCell("a2", true)), column)
        assertEquals(listOf(1, 2, 3), listOf("a1", "a2", "a3").map { Timesheet.number(page(), "A", it) })
        assertEquals(3 + Timesheet.EXTRA_ROWS, Timesheet.rows(page("a1" to 3)))
        assertEquals(24 + Timesheet.EXTRA_ROWS, Timesheet.rows(page("a1" to 3).copy(timeline = PageTimeline(frames = 24))))
    }

    @Test fun writingADrawingInsideAHoldSplitsIt() {
        assertEquals(listOf("a1" to 2, "a3" to 2), cels(Timesheet.assign(page("a1" to 4), "A", 2, "a3")))
        // On a key it replaces the drawing and keeps the length.
        assertEquals(listOf("a2" to 4), cels(Timesheet.assign(page("a1" to 4), "A", 0, "a2")))
        // Past the end the last cel holds up to the new one.
        assertEquals(listOf("a1" to 6, "a2" to 1), cels(Timesheet.assign(page("a1" to 4), "A", 6, "a2")))
        // An empty track starts with the drawing, held to the frame.
        assertEquals(listOf("a2" to 3), cels(Timesheet.assign(page(), "A", 2, "a2")))
    }

    @Test fun aKeyBecomesAHoldOfTheCelBefore() {
        assertEquals(listOf("a1" to 5), cels(Timesheet.hold(page("a1" to 2, "a2" to 3), "A", 2)))
        assertEquals(listOf("a1" to 2, "a2" to 3), cels(Timesheet.hold(page("a1" to 2, "a2" to 3), "A", 3)))
        assertEquals(listOf("a1" to 2, "a2" to 3), cels(Timesheet.hold(page("a1" to 2, "a2" to 3), "A", 0)))
    }

    @Test fun framesCanBeInsertedAndDeleted() {
        assertEquals(listOf("a1" to 3, "a2" to 1), cels(Timesheet.insertFrame(page("a1" to 2, "a2" to 1), "A", 1)))
        assertEquals(listOf("a1" to 2, "a2" to 2), cels(Timesheet.insertFrame(page("a1" to 2, "a2" to 1), "A", 9)))
        assertEquals(listOf("a1" to 1, "a2" to 1), cels(Timesheet.deleteFrame(page("a1" to 2, "a2" to 1), "A", 0)))
        val removed = Timesheet.deleteFrame(page("a1" to 2, "a2" to 1), "A", 2)
        assertEquals(listOf("a1" to 2), cels(removed))
        assertTrue("a drawing taken off the timeline shows again", removed.layers.first { it.id == "a2" }.visible)
    }

    @Test fun holdsLongerThanACelSplitIntoLinkedCels() {
        val long = Timesheet.assign(page("a1" to 240), "A", 300, "a2")
        assertEquals(listOf("a1" to 240, "a1" to 60, "a2" to 1), cels(long))
        assertEquals(300, Timesheet.column(long.layers.first().animation!!).indexOfLast { it.key })
    }

    @Test fun theShownCelStaysAndOthersHide() {
        val start = page("a1" to 2, "a2" to 2).let { AnimationEdits.show(it, "A", "a2") }
        val edited = Timesheet.assign(start, "A", 1, "a3")
        assertEquals("a2", edited.layers.first().animation!!.current)
        assertTrue(edited.layers.first { it.id == "a2" }.visible)
        assertFalse(edited.layers.first { it.id == "a3" }.visible)
        val gone = Timesheet.assign(start, "A", 2, "a1")
        assertEquals("a1", gone.layers.first().animation!!.current)
    }

    @Test fun aRewrittenColumnAndTheFrameShownFollowThePageClock() {
        val cells = listOf(SheetCell("a2", true), SheetCell("a2", false), SheetCell("a2", true), SheetCell("a1", true))
        val written = Timesheet.setColumn(page("a1" to 1), "A", cells)
        assertEquals(listOf("a2" to 2, "a2" to 1, "a1" to 1), cels(written))
        val shown = Timesheet.showFrame(written, 3)
        assertEquals("a1", shown.layers.first().animation!!.current)
        assertTrue(shown.layers.first { it.id == "a1" }.visible)
        assertFalse(shown.layers.first { it.id == "a2" }.visible)
    }
}
