package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's auto action editing: steps dragged to a new place, actions duplicated or sent to another set; recorded settings kept. */
class AutoActionEditingTest {
    private val action = AutoAction("a", "A", listOf("one", "two", "three"), skipped = setOf(0),
        settings = mapOf(2 to "{\"x\":1}"), asking = setOf(2))

    @Test fun `a dragged step keeps its switches and settings`() {
        val moved = AutoActions.movedStep(action, from = 2, to = 0)
        assertEquals(listOf("three", "one", "two"), moved.steps)
        assertEquals(setOf(1), moved.skipped)
        assertEquals(mapOf(0 to "{\"x\":1}"), moved.settings)
        assertEquals(setOf(0), moved.asking)
        val removed = AutoActions.withoutStep(moved, 0)
        assertEquals(listOf("one", "two"), removed.steps)
        assertTrue(removed.settings.isEmpty() && removed.asking.isEmpty())
        assertEquals(setOf(0), removed.skipped)
    }

    @Test fun `settings and the change settings switch survive storage and play with their steps`() {
        val decoded = AutoActionCodec.decode(AutoActionCodec.encode(listOf(action))).single()
        assertEquals(action, decoded)
        assertEquals(listOf(AutoActionStep("two"), AutoActionStep("three", "{\"x\":1}", ask = true)), decoded.playableSteps())
        val switched = AutoActions.toggledAsking(decoded, 2)
        assertEquals(false, switched.playableSteps().last().ask)
    }

    @Test fun `actions are dragged within their set, duplicated, and moved or copied to another set`() {
        val values = listOf(action, AutoAction("b", "B", set = "s"), AutoAction("c", "C"))
        assertEquals(listOf("c", "b", "a"), AutoActions.movedAction(values, "c", 0).map { it.id })
        val duplicated = AutoActions.duplicated(values, "a", "a2", "A copy")
        assertEquals(listOf("a", "a2", "b", "c"), duplicated.map { it.id })
        assertEquals(action.steps, duplicated[1].steps); assertEquals(action.settings, duplicated[1].settings)
        assertEquals("s", AutoActions.toSet(values, "a", "s").first { it.id == "a" }.set)
        val copied = AutoActions.toSet(values, "a", "s", copyId = "a3")
        assertEquals(AutoActions.DEFAULT_SET, copied.first { it.id == "a" }.set)
        assertEquals("s", copied.first { it.id == "a3" }.set)
    }

    @Test fun `filters reopen with the values last applied, by kind`() {
        val blur = RasterFilterPreset(kind = 0, strength = 7f)
        val memory = RasterFilterMemoryCodec.decode(RasterFilterMemoryCodec.encode(mapOf(0 to blur)))
        assertEquals(7f, memory[0]?.strength)
        assertTrue(RasterFilterMemoryCodec.decode("not json").isEmpty())
        val step = RasterFilterStep(RasterFilterPreset(kind = RasterFilterPreset.MATCH_COLOR_KIND))
        assertEquals("Match color needs its reference layer from the dialog", false, step.replaysWithoutDialog)
        assertEquals(false, RasterFilterStep(blur, visibleCopy = true).replaysWithoutDialog)
        assertEquals(7f, RasterFilterStepCodec.decode(RasterFilterStepCodec.encode(RasterFilterStep(blur)))!!.preset.strength)
    }
}
