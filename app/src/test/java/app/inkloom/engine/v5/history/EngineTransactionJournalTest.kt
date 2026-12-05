package app.inkloom.engine.v5.history

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineTransactionJournalTest {
    @Test fun undoIntervalJoinsTheSameToolsQuickStepsAndKeepsOthersApart() {
        val history = EngineTransactionJournal().apply { mergeWithinNanos = 1_000_000_000L }
        var strokes = 0
        fun stroke(tool: String, at: Long) { strokes++; history.record(EngineTransaction(undo = { strokes-- }, redo = { strokes++ }), tool, at) }
        stroke("pen", 0L); stroke("pen", 500_000_000L)
        stroke("pen", 3_000_000_000L)
        stroke("eraser", 3_100_000_000L)
        history.takeUndo()!!.undo(); assertEquals("another tool is its own step", 3, strokes)
        history.takeUndo()!!.undo(); assertEquals("a late stroke is its own step", 2, strokes)
        history.takeUndo()!!.undo(); assertEquals("the two quick strokes undo together", 0, strokes)
        history.takeRedo()!!.redo(); assertEquals(2, strokes)
    }

    @Test fun externalFillIsOneUndoAndOneRedoAction() {
        val history = EngineTransactionJournal()
        var fills = 1
        history.record(EngineTransaction(undo = { fills-- }, redo = { fills++ }))

        history.takeUndo()!!.undo()
        assertEquals(0, fills)
        history.takeRedo()!!.redo()
        assertEquals(1, fills)
    }

    @Test fun clearingHistoryDisposesRetainedFillAssetsExactlyOnce() {
        val history = EngineTransactionJournal()
        var releases = 0
        history.record(EngineTransaction({}, {}, dispose = { releases++ }))
        history.clear()
        assertEquals(1, releases)
    }

    @Test fun boundedJournalDisposesEvictedTransactionsWithoutGrowingForever() {
        var releases = 0
        val history = EngineTransactionJournal(capacity = 100)
        repeat(1_000) {
            history.record(EngineTransaction({}, {}, dispose = { releases++ }))
        }
        assertEquals(900, releases)
        history.clear()
        assertEquals(1_000, releases)
    }

    @Test fun clearOwnsASnapshotBeforeAReentrantDisposeCallbackRuns() {
        val history = EngineTransactionJournal()
        var releases = 0
        history.record(EngineTransaction({}, {}, dispose = {
            releases++
            history.record(EngineTransaction({}, {}, dispose = { releases++ }))
        }))

        history.clear()
        assertEquals(1, releases)
        history.clear()
        assertEquals(2, releases)
    }

    @Test fun listShowsEveryStepOldestFirstAndHowManyAreApplied() {
        val history = EngineTransactionJournal()
        history.record(EngineTransaction({}, {}, step = HistoryStep.STROKE))
        history.record(EngineTransaction({}, {}, step = HistoryStep.FILL))
        history.record(EngineTransaction({}, {}, step = HistoryStep.ERASE))
        history.takeUndo(); history.takeUndo()

        assertEquals(HistoryList(listOf(HistoryStep.STROKE, HistoryStep.FILL, HistoryStep.ERASE), 1), history.list())
        history.takeRedo()
        assertEquals(2, history.list().position)
        history.record(EngineTransaction({}, {}, step = HistoryStep.LAYER))
        assertEquals(HistoryList(listOf(HistoryStep.STROKE, HistoryStep.FILL, HistoryStep.LAYER), 3), history.list())
    }

    @Test fun unnamedStepsAreEdits() {
        val history = EngineTransactionJournal()
        history.record(EngineTransaction({}, {}))
        assertEquals(listOf(HistoryStep.EDIT), history.list().steps)
    }

    @Test fun loweringCapacityReleasesTheOldestStepsAtOnce() {
        val history = EngineTransactionJournal()
        val released = mutableListOf<Int>()
        repeat(30) { i -> history.record(EngineTransaction({}, {}, dispose = { released += i })) }
        history.capacity = 20
        assertEquals((0 until 10).toList(), released)
        assertEquals(20, history.list().position)
        history.capacity = 1
        assertEquals("never below the minimum", EngineTransactionJournal.MINIMUM_CAPACITY, history.capacity)
        history.capacity = 1_000
        assertEquals(EngineTransactionJournal.MAXIMUM_CAPACITY, history.capacity)
    }

    @Test fun revertKnowsWhenTheOpenedFileIsOutOfReach() {
        val history = EngineTransactionJournal(capacity = EngineTransactionJournal.MINIMUM_CAPACITY)
        repeat(EngineTransactionJournal.MINIMUM_CAPACITY) { history.record(EngineTransaction({}, {})) }
        assertEquals("every step since opening is still held", false, history.lostOldest)
        history.record(EngineTransaction({}, {}))
        assertEquals("the first step fell off", true, history.lostOldest)
        history.clear()
        assertEquals(false, history.lostOldest)
    }

    @Test fun bigPixelStepsGiveWayBeforeTheyRunTheAppOutOfMemory() {
        // Each full-canvas step keeps its tiles (before and after) in memory; steps alone set no limit on a big canvas.
        val held = mutableSetOf<Int>()
        val stepBytes = 100L
        val history = EngineTransactionJournal(capacity = 100, maxHistoryBytes = 350L, liveBytes = { held.size * stepBytes })
        repeat(10) { step ->
            held += step
            history.record(EngineTransaction(undo = {}, redo = {}, dispose = { held -= step }))
        }
        assertEquals("the newest steps that fit stay", listOf(7, 8, 9), held.sorted())
        assertEquals(3, history.size)
        assertEquals(true, history.lostOldest)
        // Memory held outside the history (a leak, a preview) does not empty it.
        val outside = EngineTransactionJournal(capacity = 100, maxHistoryBytes = 350L, liveBytes = { 1_000L })
        repeat(5) { outside.record(EngineTransaction(undo = {}, redo = {})) }
        assertEquals(true, outside.size >= 4)
    }
}
