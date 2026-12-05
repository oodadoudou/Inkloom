package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationCelNavigationTest {
    private fun page(cels: List<String>, current: String, extraFolder: Boolean = false): InkPage {
        val ids = cels.distinct()
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER,
            animation = AnimationFolder(cels = cels.map { AnimationCel(it) }, current = current))
        val layers = listOf(folder) + ids.map { InkLayer(id = it, name = it, parentId = "f", visible = it == current)} +
            listOf(InkLayer(id = "ink", name = "Ink")) +
            (if (extraFolder) listOf(InkLayer(id = "g", name = "Run", role = LayerRole.FOLDER, animation = AnimationFolder(cels = listOf(AnimationCel("r")), current = "r")),
                InkLayer(id = "r", name = "r", parentId = "g")) else emptyList())
        return InkPage(layers = layers)
    }

    @Test fun stepsWrapAroundAndALinkedCelCountsOnce() {
        val folder = AnimationFolder(cels = listOf("a", "b", "a", "c").map { AnimationCel(it) }, current = "a")
        assertEquals("b", AnimationCelNavigation.step(folder, 1))
        assertEquals("c", AnimationCelNavigation.step(folder.copy(current = "b"), 1))
        assertEquals("a", AnimationCelNavigation.step(folder.copy(current = "c"), 1))
        assertEquals("c", AnimationCelNavigation.step(folder, -1))
        assertEquals("a", AnimationCelNavigation.step(folder.copy(current = null), 1))
        assertNull(AnimationCelNavigation.step(AnimationFolder(), 1))
    }

    @Test fun nextAndPreviousShowTheCelAndHideTheRest() {
        val (next, shown) = AnimationCelNavigation.run(page(listOf("a", "b", "c"), "a"), "a", CelCommand.NEXT, AnimationNames())!!
        assertEquals("b", shown)
        assertEquals("b", next.layers.first { it.id == "f" }.animation!!.current)
        assertTrue(next.layers.first { it.id == "b" }.visible)
        assertFalse(next.layers.first { it.id == "a" }.visible)
        assertEquals("c", AnimationCelNavigation.run(page(listOf("a", "b", "c"), "a"), "a", CelCommand.PREVIOUS, AnimationNames())!!.second)
    }

    @Test fun newCelTakesTheNextFrameAfterTheShownOneAndIsShown() {
        val (next, made) = AnimationCelNavigation.run(page(listOf("a", "b"), "a"), "a", CelCommand.NEW, AnimationNames())!!
        val animation = next.layers.first { it.id == "f" }.animation!!
        // As CSP: the current frame has a cel, so the new cel is assigned at the next frame.
        assertEquals(listOf("a", made), animation.cels.map { it.layerId })
        assertEquals(made, animation.current)
        assertFalse(next.layers.first { it.id == "b" }.visible)
    }

    @Test fun theFolderComesFromTheActiveLayerThenTheOpenTimelineThenTheOnlyFolder() {
        // The active layer is outside any animation folder; the page has one, so that one is used.
        assertEquals("b", AnimationCelNavigation.run(page(listOf("a", "b"), "a"), "ink", CelCommand.NEXT, AnimationNames())!!.second)
        // Two folders: the active layer's wins, else the timeline's, else nothing.
        val two = page(listOf("a", "b"), "a", extraFolder = true)
        assertEquals("b", AnimationCelNavigation.run(two, "a", CelCommand.NEXT, AnimationNames(), fallbackFolderId = "g")!!.second)
        assertEquals("b", AnimationCelNavigation.run(two, "f", CelCommand.NEXT, AnimationNames())!!.second)
        assertNull(AnimationCelNavigation.run(two, "ink", CelCommand.NEXT, AnimationNames()))
        assertEquals("b", AnimationCelNavigation.run(two, "ink", CelCommand.NEXT, AnimationNames(), fallbackFolderId = "f")!!.second)
        // One cel: nothing to step to.
        assertNull(AnimationCelNavigation.run(two, "r", CelCommand.NEXT, AnimationNames()))
        assertNull(AnimationCelNavigation.run(InkPage(layers = listOf(InkLayer(id = "ink", name = "Ink"))), "ink", CelCommand.NEW, AnimationNames()))
    }

    @Test fun nextCelStepsFromTheLockedCelAndMovesTheLock() {
        // The page shows "a" but "b" is locked as editing target: Next cel goes to "c", which becomes the locked cel.
        val start = page(listOf("a", "b", "c"), "a").let { p ->
            AnimationEdits.update(p, "f") { it.copy(lightTable = it.lightTable.copy(lockedCel = "b")) }
        }
        val (next, shown) = AnimationCelNavigation.run(start, "a", CelCommand.NEXT, AnimationNames())!!
        assertEquals("c", shown)
        assertEquals("c", next.layers.first { it.id == "f" }.animation!!.lightTable.lockedCel)
    }
}
