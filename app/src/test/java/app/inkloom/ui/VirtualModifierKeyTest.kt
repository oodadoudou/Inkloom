package app.inkloom.ui

import android.view.KeyEvent
import app.inkloom.settings.ModifierKeyAssignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualModifierKeyTest {
    private var now = 0L
    private val key = VirtualModifierKey { now }

    @Test fun holdingIsActiveOnlyWhileTheFingerIsDown() {
        key.press()
        assertTrue(key.modifiers.shift)
        key.contactStarted(); key.contactEnded()
        assertTrue("still held after a stroke", key.modifiers.shift)
        key.release(tap = true)
        assertEquals("a used hold is not a tap", CanvasModifiers.NONE, key.modifiers)
        assertEquals(ModifierLatch.OFF, key.state.latch)
    }

    @Test fun aTapLatchesForOneContact() {
        tap()
        assertEquals(ModifierLatch.ONCE, key.state.latch)
        assertTrue(key.modifiers.shift)
        key.contactStarted()
        assertTrue("active for the whole contact", key.modifiers.shift)
        key.contactEnded()
        assertFalse(key.modifiers.shift)
    }

    @Test fun aLongHoldWithoutAContactIsNotATap() {
        key.press(); key.release(tap = false)
        assertFalse(key.state.active)
    }

    @Test fun aDoubleTapLocksUntilTappedAgain() {
        tap(); now += 200L; tap()
        assertEquals(ModifierLatch.LOCKED, key.state.latch)
        repeat(3) { key.contactStarted(); key.contactEnded() }
        assertTrue("locked through strokes", key.modifiers.shift)
        now += 1_000L; tap()
        assertFalse(key.state.active)
    }

    @Test fun aSlowSecondTapUnlatches() {
        tap(); now += VirtualModifierState.DOUBLE_TAP_MILLIS + 1; tap()
        assertEquals(ModifierLatch.OFF, key.state.latch)
    }

    @Test fun draggingTheKeyNeitherHoldsNorTaps() {
        key.press(); key.cancelHold(); key.release(tap = true)
        assertFalse(key.state.active)
    }

    @Test fun spaceIsPressedAndReleasedWithTheKey() {
        val presses = mutableListOf<Boolean>()
        key.onSpace = { presses += it }
        key.assignment = ModifierKeyAssignment.SPACE
        key.press()
        assertEquals("Space is not a keyboard modifier", CanvasModifiers(space = true), key.modifiers)
        key.contactStarted(); key.release(tap = true)
        assertEquals(listOf(true, false), presses)
        tap()
        assertEquals("a latch keeps Space down", listOf(true, false, true), presses)
        key.contactStarted(); key.contactEnded()
        assertEquals(listOf(true, false, true, false), presses)
    }

    @Test fun reassigningWhileActiveMovesSpace() {
        val presses = mutableListOf<Boolean>()
        key.onSpace = { presses += it }
        tap(); tap()
        key.assignment = ModifierKeyAssignment.SPACE
        key.assignment = ModifierKeyAssignment.CTRL_ALT
        assertEquals(listOf(true, false), presses)
        assertEquals(CanvasModifiers(ctrl = true, alt = true), key.modifiers)
    }

    @Test fun resetReleasesEverything() {
        val presses = mutableListOf<Boolean>()
        key.onSpace = { presses += it }
        key.assignment = ModifierKeyAssignment.SPACE
        key.press()
        key.reset()
        assertFalse(key.state.active)
        assertEquals(listOf(true, false), presses)
    }

    @Test fun changesAreReportedOncePerChange() {
        val states = mutableListOf<VirtualModifierState>()
        key.onChanged = { states += it }
        key.contactEnded()
        key.press(); key.press()
        assertEquals(1, states.size)
    }

    @Test fun hardwareMetaAndTheKeyMerge() {
        val merged = CanvasModifiers.fromMeta(KeyEvent.META_CTRL_ON) + CanvasModifiers.of(ModifierKeyAssignment.ALT)
        assertEquals(CanvasModifiers(ctrl = true, alt = true), merged)
        assertEquals(CanvasModifiers(shift = true), CanvasModifiers.fromMeta(KeyEvent.META_SHIFT_ON))
        assertEquals(CanvasModifiers.NONE, CanvasModifiers.fromMeta(0))
    }

    private fun tap() { key.press(); key.release(tap = true) }
}
