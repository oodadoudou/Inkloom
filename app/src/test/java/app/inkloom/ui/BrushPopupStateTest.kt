package app.inkloom.ui

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPopupStateTest {
    private var now = 10_000L
    private val state = BrushPopupState { now }
    private val rail = BrushPopupRequest(IntRect(4, 120, 36, 152), BrushPopupSide.BESIDE, "Pen")

    @Test fun aTapOpensItAndASecondTapClosesIt() {
        state.toggle(rail)
        assertEquals(rail, state.request)
        now += 50
        state.toggle(rail)
        assertFalse(state.isOpen)
    }

    @Test fun theTapThatClosedItFromOutsideDoesNotReopenIt() {
        state.toggle(rail)
        now += 1_000
        // The button's tap reaches the pop-up first, as a touch outside it...
        state.dismiss()
        now += 120
        // ...then the button itself.
        state.toggle(rail)
        assertNull(state.request)
        now += 1_000
        state.toggle(rail)
        assertTrue(state.isOpen)
    }

    @Test fun closingWhenClosedChangesNothing() {
        state.dismiss()
        state.toggle(rail)
        assertTrue("an idle dismiss must not swallow the next tap", state.isOpen)
    }

    @Test fun aCloseFromTheEditorDoesNotHoldBackTheNextTap() {
        state.toggle(rail)
        state.close()
        now += 10
        state.toggle(rail)
        assertTrue(state.isOpen)
    }

    @Test fun theEraserOpensOnItsOwnGroup() {
        val eraser = BrushPopupRequest(IntRect(4, 160, 36, 192), BrushPopupSide.BESIDE, "Erasers")
        state.toggle(eraser)
        assertEquals("Erasers", state.request?.group)
    }
}
