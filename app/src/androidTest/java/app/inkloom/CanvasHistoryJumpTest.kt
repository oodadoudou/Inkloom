package app.inkloom

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.history.HistoryList
import app.inkloom.engine.v5.history.HistoryStep
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The canvas journal behind Window > History: named steps, jumping back and forward, and the undo limit. */
@RunWith(AndroidJUnit4::class)
class CanvasHistoryJumpTest {
    private fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    @Test fun jumpingUndoesAndRedoesEveryStepInBetween() {
        var applied = 0
        val seen = mutableListOf<HistoryList>()
        lateinit var view: InkCanvasView
        onMain {
            view = InkCanvasView(ApplicationProvider.getApplicationContext())
            view.onHistoryChanged = { seen += it }
            listOf(HistoryStep.STROKE, HistoryStep.FILL, HistoryStep.ERASE, HistoryStep.LAYER).forEach { step ->
                applied++
                view.recordExternalEdit(undo = { applied-- }, redo = { applied++ }, step = step)
            }
        }
        assertEquals(HistoryList(listOf(HistoryStep.STROKE, HistoryStep.FILL, HistoryStep.ERASE, HistoryStep.LAYER), 4), seen.last())
        onMain { view.jumpToHistory(1) }
        assertEquals(1, applied)
        assertEquals(1, view.historyList.position)
        onMain { view.jumpToHistory(3) }
        assertEquals(3, applied)
        onMain { view.jumpToHistory(0) }
        assertEquals(0, applied)
        assertEquals(0, seen.last().position)
        onMain { view.jumpToHistory(99) }
        assertEquals("past the end stops at the newest step", 4, applied)
    }

    @Test fun undoLimitTrimsTheOldestSteps() {
        lateinit var view: InkCanvasView
        onMain {
            view = InkCanvasView(ApplicationProvider.getApplicationContext())
            repeat(40) { view.recordExternalEdit(undo = {}, redo = {}) }
            view.undoSteps = 25
        }
        assertEquals(25, view.historyList.steps.size)
        assertEquals(25, view.undoSteps)
    }
}
