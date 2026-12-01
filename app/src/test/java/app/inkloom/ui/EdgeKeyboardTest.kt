package app.inkloom.ui

import app.inkloom.settings.AppSettings
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.ModifierKeyAssignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeKeyboardTest {
    private var now = 0L
    private fun key(assignment: ModifierKeyAssignment) = VirtualModifierKey { now }.apply { this.assignment = assignment }

    @Test fun theCanvasSeesEveryEdgeKeyHeldAtOnce() {
        val host = key(ModifierKeyAssignment.SHIFT)
        val ctrl = key(ModifierKeyAssignment.CTRL); val alt = key(ModifierKeyAssignment.ALT)
        host.companions = listOf(ctrl, alt)
        ctrl.press(); alt.press()
        assertEquals(CanvasModifiers(ctrl = true, alt = true), host.modifiers)
        ctrl.release(tap = false); alt.release(tap = false)
        assertEquals(CanvasModifiers.NONE, host.modifiers)
    }

    @Test fun aTappedEdgeKeyLastsOneContact() {
        val host = key(ModifierKeyAssignment.SHIFT)
        val ctrl = key(ModifierKeyAssignment.CTRL)
        host.companions = listOf(ctrl)
        ctrl.press(); now += 50; ctrl.release(tap = true)
        assertTrue(host.modifiers.ctrl)
        host.contactStarted(); host.contactEnded()
        assertEquals(CanvasModifiers.NONE, host.modifiers)
    }

    @Test fun theEdgeKeyboardSettingsAreKept() {
        val look = CanvasPreferences(edgeKeyboard = true, edgeKeyboardRight = true, edgeTouchKeys = listOf("UNDO"))
        assertEquals(look, CanvasPreferences.decode(look.encode()))
        assertTrue(edgeKeyboardOn(AppSettings(canvasPreferences = look.encode())))
    }
}
