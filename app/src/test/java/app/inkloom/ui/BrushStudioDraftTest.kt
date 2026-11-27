package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushOptionDescriptors
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.BrushStudioPadStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP8b: the palette saves each finished gesture once, and lays itself out for its panel. */
class BrushStudioDraftTest {
    private val pencil = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })
    private val flow = BrushOptionDescriptors.option("flow")

    @Test fun aDragSavesOnceWhenItEnds() {
        var draft = BrushStudioDraft(pencil)
        assertNull("nothing to save before a change", draft.pending())
        listOf(.2f, .3f, .4f).forEach { draft = draft.change(flow.apply(draft.current, it)) }
        val pending = requireNotNull(draft.pending())
        assertEquals(.4f, flow.get(pending), .001f)
        draft = draft.savedNow()
        assertNull("a finished gesture leaves nothing pending", draft.pending())
        assertEquals(pending, draft.saved)
    }

    @Test fun aGestureBackWhereItStartedSavesNothing() {
        val start = flow.get(pencil)
        val draft = BrushStudioDraft(pencil).change(flow.apply(pencil, .9f)).change(flow.apply(pencil, start))
        assertFalse(draft.changed)
        assertNull(draft.pending())
    }

    @Test fun aFailedSaveReturnsToTheBrush() {
        val draft = BrushStudioDraft(pencil).change(flow.apply(pencil, .1f)).reverted()
        assertEquals(pencil, draft.current)
        assertFalse(draft.changed)
    }

    @Test fun phoneWidthsOfferTheCategoriesAsAMenu() {
        listOf(320f, 375f, 430f).forEach { width ->
            val layout = BrushStudioBodyLayout.of(width, 600f, padShown = true)
            assertEquals("$width dp", BrushStudioBodyLayout.Categories.MENU, layout.categories)
            assertEquals(BrushStudioBodyLayout.Pad.BELOW, layout.pad)
            assertTrue(layout.padHeight in 120f..220f)
        }
    }

    @Test fun aWidePanelListsCategoriesAndPutsThePadBeside() {
        val docked = BrushStudioBodyLayout.of(520f, 620f, padShown = false)
        assertEquals(BrushStudioBodyLayout.Categories.LIST, docked.categories)
        assertEquals(124f, docked.categoryWidth)
        assertEquals(BrushStudioBodyLayout.Pad.NONE, docked.pad)
        val wide = BrushStudioBodyLayout.of(900f, 700f, padShown = true)
        assertEquals(BrushStudioBodyLayout.Pad.SIDE, wide.pad)
        assertEquals(148f, wide.categoryWidth)
    }

    @Test fun aShortPanelKeepsRoomForItsRows() {
        val short = BrushStudioBodyLayout.of(460f, 240f, padShown = true)
        assertEquals(120f, short.padHeight)
        assertEquals(104f, short.categoryWidth)
    }

    @Test fun thePadStartsHiddenOnATabletAndShownOnAPhone() {
        assertTrue(BrushStudioPadStore.defaultShown(360))
        assertTrue(BrushStudioPadStore.defaultShown(599))
        assertFalse(BrushStudioPadStore.defaultShown(600))
        assertFalse(BrushStudioPadStore.defaultShown(800))
    }
}
