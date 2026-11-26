package app.inkloom.ui

import app.inkloom.document.ComicBinding
import app.inkloom.document.ComicMargins
import app.inkloom.document.ComicPresets
import app.inkloom.document.InkPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicSetupDraftTest {
    private val b5 = ComicPresets.byKey("b5")!!.setup
    private val a5 = ComicPresets.byKey("a5")!!.setup

    @Test fun fieldsRoundTripAndReadCommaDecimals() {
        val draft = ComicSetupDraft.of(b5)
        assertEquals("182", draft.trimWidth)
        assertEquals(b5, draft.toSetup(b5))
        val typed = draft.copy(bleed = "2,5", top = "17.5", binding = ComicBinding.RIGHT, firstPageLeft = true, startAt = "3")
        val setup = typed.toSetup(b5)!!
        assertEquals(2.5f, setup.bleed)
        assertEquals(17.5f, setup.safe.top)
        assertEquals(ComicBinding.RIGHT, setup.binding)
        assertEquals(3, setup.numbers.startAt)
        assertEquals("2.5", ComicSetupDraft.format(2.5f))
    }

    @Test fun missingNumbersGiveNoSetup() {
        assertNull(ComicSetupDraft.of(b5).copy(trimWidth = "").toSetup(b5))
        assertNull(ComicSetupDraft.of(b5).copy(fontSize = "x").toSetup(b5))
        assertNull(ComicSetupDraft.of(b5).copy(startAt = "").toSetup(b5))
    }

    @Test fun presetsReplaceSizeButKeepBindingAndNumbers() {
        val draft = ComicSetupDraft.of(b5.copy(binding = ComicBinding.RIGHT, firstPageLeft = true)).withPreset(a5)
        val setup = draft.toSetup(b5)!!
        assertEquals(148f, setup.trimWidth)
        assertEquals(a5.safe, setup.safe)
        assertEquals(ComicBinding.RIGHT, setup.binding)
    }

    @Test fun aPageWithoutSetupStartsFromItsOwnSize() {
        assertEquals(b5, ComicSetupDraft.forPage(InkPage(width = 2591f, height = 3624f, dpi = 350f)))
        // A4 at 300 dpi (2480 × 3508) is 210 × 297 mm: the trim is that less 3 mm bleed a side.
        val a4Paper = ComicSetupDraft.forPage(InkPage(width = 2480f, height = 3508f, dpi = 300f))
        assertEquals(204f, a4Paper.trimWidth, .05f)
        assertEquals(291f, a4Paper.trimHeight, .05f)
        assertEquals(3f, a4Paper.bleed)
        assertEquals(ComicMargins(16.3f, 16.3f, 16.3f, 16.3f), a4Paper.safe)
        assertNull(a4Paper.problem())
        assertEquals("too small for a finish size", b5, ComicSetupDraft.forPage(InkPage(width = 64f, height = 64f, dpi = 300f)))
    }
}
