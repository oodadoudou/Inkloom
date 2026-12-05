package app.inkloom.document

import app.inkloom.settings.ObjectSelectionMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ObjectPickTest {
    @Test
    fun tappingAPickedObjectInToggleModeDropsItButPressingItKeepsTheGroupForAMove() {
        val picked = setOf("a", "b")
        assertEquals(picked, ObjectPick.pressed(picked, "a", ObjectSelectionMode.TOGGLE))
        assertEquals(setOf("b"), ObjectPick.tapped(picked, "a", ObjectSelectionMode.TOGGLE))
        assertEquals(setOf("a", "b", "c"), ObjectPick.pressed(picked, "c", ObjectSelectionMode.ADD))
        assertEquals(setOf("a"), ObjectPick.tapped(picked, "a", ObjectSelectionMode.NEW))
    }

    @Test
    fun anAreaDragAddsRemovesOrReplacesAsTheSelectionModeSays() {
        val before = setOf("a", "b")
        val hit = setOf("b", "c")
        assertEquals(hit, ObjectSelectionMode.NEW.applied(before, hit))
        assertEquals(setOf("a", "b", "c"), ObjectSelectionMode.ADD.applied(before, hit))
        assertEquals(setOf("a"), ObjectSelectionMode.REMOVE.applied(before, hit))
        assertEquals(setOf("a", "c"), ObjectSelectionMode.TOGGLE.applied(before, hit))
        assertEquals(emptySet<String>(), ObjectSelectionMode.NEW.applied(before, emptySet()))
    }

    @Test
    fun theAreaPicksOnlyObjectsItTouches() {
        val inside = PageElement.Shape(id = "in", x = .1f, y = .1f, width = 100f, height = 100f)
        val outside = PageElement.Shape(id = "out", x = .6f, y = .6f, width = 100f, height = 100f)
        assertEquals(setOf("in"), ObjectPick.inRectangle(listOf(inside, outside), 1000f, 1000f, .15f, .15f, .5f, .5f))
    }
}
