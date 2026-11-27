package app.inkloom.settings

import app.inkloom.document.InkTextAlignment
import app.inkloom.document.PageElement
import app.inkloom.model.EditorTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPropertyPinsTest {
    @Test
    fun everyToolStartsOnCspDefaults() {
        val pins = ToolPropertyPins()
        assertEquals(listOf(ToolPropertyPins.FILL_CLOSE_GAP, ToolPropertyPins.FILL_TOLERANCE, ToolPropertyPins.FILL_AREA_SCALING), pins.stored(EditorTool.FILL))
        assertEquals(ToolPropertyPins.SELECT_MODE, pins.stored(EditorTool.SELECT).first())
        assertTrue(ToolPropertyPins.TEXT_SIZE in pins.stored(EditorTool.TEXT))
        assertTrue(ToolPropertyPins.RULER_SNAP in pins.stored(EditorTool.RULER))
    }

    @Test
    fun pinnedKeepsOrderAndDropsWhatTheSubToolDoesNotOffer() {
        val pins = ToolPropertyPins()
        assertEquals(listOf(ToolPropertyPins.SELECT_MODE), pins.pinned(EditorTool.SELECT, setOf(ToolPropertyPins.SELECT_MODE, "select.filter")))
        assertEquals(listOf(ToolPropertyPins.FILL_CLOSE_GAP, ToolPropertyPins.FILL_AREA_SCALING),
            pins.pinned(EditorTool.FILL, listOf(ToolPropertyPins.FILL_AREA_SCALING, ToolPropertyPins.FILL_CLOSE_GAP)))
    }

    @Test
    fun togglingAddsLastRemovesInPlaceAndOnlyTouchesThatTool() {
        val added = ToolPropertyPins().toggled(EditorTool.FILL, "fill.antiAlias", true)
        assertEquals(ToolPropertyPins.defaults(EditorTool.FILL) + "fill.antiAlias", added.stored(EditorTool.FILL))
        val removed = added.toggled(EditorTool.FILL, ToolPropertyPins.FILL_TOLERANCE, false)
        assertEquals(listOf(ToolPropertyPins.FILL_CLOSE_GAP, ToolPropertyPins.FILL_AREA_SCALING, "fill.antiAlias"), removed.stored(EditorTool.FILL))
        assertEquals(ToolPropertyPins.defaults(EditorTool.SELECT), removed.stored(EditorTool.SELECT))
        assertSame(removed, removed.toggled(EditorTool.FILL, "fill.antiAlias", true))
        assertSame(removed, removed.toggled(EditorTool.FILL, "missing", false))
        assertSame(removed, removed.toggled(EditorTool.FILL, " ", true))
    }

    @Test
    fun pinsSurviveEncodingAndADamagedRecordFallsBackToDefaults() {
        val pins = ToolPropertyPins().toggled(EditorTool.RULER, ToolPropertyPins.RULER_SIDES, false)
        assertEquals(pins, ToolPropertyPins.decode(ToolPropertyPins.encode(pins)))
        assertEquals(ToolPropertyPins(), ToolPropertyPins.decode("{not json"))
        assertEquals(ToolPropertyPins(), ToolPropertyPins.decode(null))
    }

    @Test
    fun textToolSettingsStayInRangeAndSetTheNextText() {
        val settings = TextToolSettings(size = 9_000f, edge = -3f, bold = true, vertical = true, alignment = InkTextAlignment.CENTER, font = "system:serif")
        val normalized = settings.normalized()
        assertEquals(TextToolSettings.sizeRange.endInclusive, normalized.size)
        assertEquals(0f, normalized.edge)
        val text = settings.applied(PageElement.Text(x = .1f, y = .2f, text = "Hi"), 0xFF336699)
        assertEquals("system:serif", text.fontFamily)
        assertTrue(text.bold && text.vertical)
        assertFalse(text.italic)
        assertEquals(InkTextAlignment.CENTER, text.alignment)
        assertEquals(0xFF336699, text.colorArgb)
        assertEquals(TextToolSettings.sizeRange.endInclusive, text.textSize)
        assertEquals(normalized, TextToolSettings.decode(TextToolSettings.encode(settings)))
        assertEquals(TextToolSettings(), TextToolSettings.decode("[]"))
    }
}
