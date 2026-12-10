package app.inkloom.settings

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldedWheelTest {
    private val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN).layout

    private fun heights(layout: EditorPanelLayout): Map<EditorPanel, Float> =
        EditorPanelLayouts.slots(layout, 1440f, 860f).mapNotNull { slot ->
            (slot.node as? PanelNode.Tabs)?.let { it.active to slot.rect.height }
        }.toMap()

    @Test fun foldingTheWheelGivesItsHeightToThePalettesUnderIt() {
        assertTrue(preset.compact)
        val open = heights(preset)
        val folded = heights(preset.copy(wheelFolded = true))
        assertEquals(EditorPanelLayouts.foldedWheelHeight, folded.getValue(EditorPanel.WHEEL), .5f)
        val freed = open.getValue(EditorPanel.WHEEL) - folded.getValue(EditorPanel.WHEEL)
        assertTrue("the wheel gave up $freed dp", freed > 80f)
        // The palettes in between keep their size; the brush size dots at the bottom take it all.
        listOf(EditorPanel.TOOLBOX, EditorPanel.BRUSHES, EditorPanel.PROPERTIES).forEach {
            assertEquals("$it", open.getValue(it), folded.getValue(it), .01f)
        }
        assertEquals(open.getValue(EditorPanel.BRUSH_SIZE) + freed, folded.getValue(EditorPanel.BRUSH_SIZE), .5f)
        // The left column does not move.
        listOf(EditorPanel.NAVIGATOR, EditorPanel.LAYERS).forEach { assertEquals(open.getValue(it), folded.getValue(it), .01f) }
    }

    @Test fun aFoldedWheelOverAnOpenPaletteHandsThatPaletteTheRoom() {
        val sliders = preset.copy(open = preset.open + EditorPanel.SLIDERS)
        val open = heights(sliders); val folded = heights(sliders.copy(wheelFolded = true))
        assertEquals(EditorPanelLayouts.foldedWheelHeight, folded.getValue(EditorPanel.WHEEL), .5f)
        val freed = open.getValue(EditorPanel.WHEEL) - folded.getValue(EditorPanel.WHEEL)
        assertTrue("the wheel gave up $freed dp", freed > 0f)
        listOf(EditorPanel.SLIDERS, EditorPanel.TOOLBOX, EditorPanel.BRUSHES, EditorPanel.PROPERTIES).forEach {
            assertEquals("$it", open.getValue(it), folded.getValue(it), .01f)
        }
        assertEquals(open.getValue(EditorPanel.BRUSH_SIZE) + freed, folded.getValue(EditorPanel.BRUSH_SIZE), .5f)
        // The palettes stay in order, each moved up by what the wheel gave up.
        val slots = EditorPanelLayouts.slots(sliders.copy(wheelFolded = true), 1440f, 860f)
        val ordered = slots.filter { (it.node as? PanelNode.Tabs)?.active in listOf(EditorPanel.WHEEL, EditorPanel.SLIDERS,
            EditorPanel.TOOLBOX, EditorPanel.BRUSHES, EditorPanel.PROPERTIES, EditorPanel.BRUSH_SIZE) }.map { it.rect }.sortedBy { it.y }
        ordered.zipWithNext().forEach { (above, below) -> assertTrue("$above over $below", above.bottom <= below.y + 1.5f) }
    }

    @Test fun onlyTheCompactStyleFoldsAndTheChoiceIsSaved() {
        val roomy = preset.copy(compact = false)
        assertEquals(heights(roomy), heights(roomy.copy(wheelFolded = true)))
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val saved = json.encodeToString(EditorPanelLayout.serializer(), preset.copy(wheelFolded = true))
        assertTrue(json.decodeFromString(EditorPanelLayout.serializer(), saved).wheelFolded)
        assertFalse("older layouts open with the wheel", json.decodeFromString(EditorPanelLayout.serializer(),
            json.encodeToString(EditorPanelLayout.serializer(), preset).replace(",\"wheelFolded\":false", "")).wheelFolded)
    }

    @Test fun theFoldedHeightIsTheFoldedPalettesRows() {
        assertEquals(app.inkloom.ui.PanelMetrics.FoldedColorPanelHeight.value, EditorPanelLayouts.foldedWheelHeight, .01f)
    }
}
