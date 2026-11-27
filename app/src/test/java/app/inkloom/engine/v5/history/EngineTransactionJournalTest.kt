package app.inkloom.engine.v5.history

import org.junit.Assert.assertEquals
import org.junit.Test

class EngineTransactionJournalTest {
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
}
