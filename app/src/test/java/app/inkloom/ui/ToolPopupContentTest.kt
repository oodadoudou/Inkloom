package app.inkloom.ui

import app.inkloom.document.FillSubTool
import app.inkloom.document.RulerToolMode
import app.inkloom.document.ShapeKind
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.ToolPropertyPins
import app.inkloom.settings.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the tool pop-up lists and shows, without composing it. */
class ToolPopupContentTest {
    private val actions = ToolSubtoolActions({}, {}, ShapeKind.RECTANGLE, {}, pictureFile = true)

    @Test
    fun everyToolWithSubToolsListsThemWithOneSelected() {
        val settings = AppSettings(fillSubTool = FillSubTool.LASSO_FILL, selectionShape = SelectionShape.RECTANGLE)
        val fill = toolSubtools(EditorTool.FILL, settings, {}, actions)
        assertEquals(FillSubTool.entries.size, fill.size)
        assertEquals(listOf(FillSubTool.LASSO_FILL.name), fill.filter(ToolSubtool::selected).map(ToolSubtool::key))
        val selection = toolSubtools(EditorTool.SELECT, settings, {}, actions)
        assertEquals(SelectionSubtoolOrder.flatMap { when (it) {
            SelectionShape.BRUSH -> listOf(it.name, "ERASE_SELECTION")
            SelectionShape.FREEFORM -> listOf(it.name, "MAGNETIC_LASSO", "MIXED_LASSO")
            SelectionShape.MAGIC_WAND -> listOf(it.name, "AUTO_SELECT_OTHER_LAYERS", "AUTO_SELECT_REFERENCE_LAYER")
            else -> listOf(it.name)
        } },
            selection.map(ToolSubtool::key))
        val erasing = toolSubtools(EditorTool.SELECT, settings.copy(selectionShape = SelectionShape.BRUSH,
            selectionMode = app.inkloom.settings.SelectionMode.SUBTRACT), {}, actions)
        assertEquals("Erase selection is the selection pen subtracting", listOf("ERASE_SELECTION"),
            erasing.filter(ToolSubtool::selected).map(ToolSubtool::key))
        EditorTool.entries.forEach { tool ->
            val subtools = toolSubtools(tool, settings, {}, actions)
            assertTrue("$tool lists something", subtools.isNotEmpty())
            assertTrue("$tool has one current sub tool", subtools.count(ToolSubtool::selected) <= 1)
        }
    }

    @Test
    fun theSettingsPanelSwitchesAmongTheSelectionButtonsOwnSubTools() {
        fun shown(shape: SelectionShape) = AppSettings(selectionShape = shape).let { panelSubtools(EditorTool.SELECT, it, toolSubtools(EditorTool.SELECT, it, {}, actions)) }
        assertEquals(listOf("RECTANGLE", "ELLIPSE", "OBJECT"), shown(SelectionShape.ELLIPSE).map(ToolSubtool::key))
        assertEquals(listOf("FREEFORM", "MAGNETIC_LASSO", "POLYLINE", "MIXED_LASSO", "SHRINK"), shown(SelectionShape.POLYLINE).map(ToolSubtool::key))
        assertEquals(listOf("BRUSH", "ERASE_SELECTION"), shown(SelectionShape.BRUSH).map(ToolSubtool::key))
        // Every sub tool of the selection tool is behind one of the buttons.
        val settings = AppSettings()
        assertEquals(toolSubtools(EditorTool.SELECT, settings, {}, actions).map(ToolSubtool::key).toSet(), SelectionToolGroup.entries.flatMap { it.keys }.toSet())
        SelectionShape.entries.forEach { shape -> assertTrue("$shape is behind its button", shape.name in SelectionToolGroup.of(shape).keys ||
            shape == SelectionShape.MAGIC_WAND) }
        assertEquals("another tool shows all it has", FillSubTool.entries.size, panelSubtools(EditorTool.FILL, settings, toolSubtools(EditorTool.FILL, settings, {}, actions)).size)
        assertTrue("one sub tool needs no switch", panelSubtools(EditorTool.FILL, settings, toolSubtools(EditorTool.FILL, settings, {}, actions).take(1)).isEmpty())
    }

    @Test
    fun aSelectionButtonGoesBackToTheSubToolItWasLastOn() {
        val memory = SelectionToolMemory()
        fun subtools(shape: SelectionShape) = toolSubtools(EditorTool.SELECT, AppSettings(selectionShape = shape), {}, actions)
        assertEquals(null, memory.pick(SelectionToolGroup.LASSO, SelectionToolGroup.LASSO, subtools(SelectionShape.POLYLINE)))
        assertEquals("RECTANGLE", memory.pick(SelectionToolGroup.MARQUEE, SelectionToolGroup.LASSO, subtools(SelectionShape.POLYLINE))?.key)
        assertEquals("POLYLINE", memory.pick(SelectionToolGroup.LASSO, SelectionToolGroup.MARQUEE, subtools(SelectionShape.RECTANGLE))?.key)
    }

    @Test
    fun theMixedLassoIsTheLassoTakingCornersToo() {
        var changed: AppSettings? = null
        val settings = AppSettings(selectionShape = SelectionShape.RECTANGLE)
        toolSubtools(EditorTool.SELECT, settings, { changed = it }, actions).first { it.key == "MIXED_LASSO" }.onSelect()
        assertEquals(settings.copy(selectionShape = SelectionShape.FREEFORM, lassoMultipleInput = true).selectionShape, changed!!.selectionShape)
        assertTrue(changed!!.lassoMultipleInput)
        val selected = toolSubtools(EditorTool.SELECT, changed!!, {}, actions).filter(ToolSubtool::selected).map(ToolSubtool::key)
        assertEquals(listOf("MIXED_LASSO"), selected)
    }

    @Test
    fun rowsAlwaysShownComeFirstInTheirOrderAndAreNotPinned() {
        fun row(id: String, always: Boolean = false) = ToolSetting(id, id, always = always) { }
        val rows = listOf(row("a"), row("b", always = true), row("c"), row("d", always = true))
        assertEquals(listOf("b", "d", "c"), paletteToolSettings(rows, listOf("c")).map(ToolSetting::id))
        assertEquals("the context bar keeps the pins", listOf("c"), shownToolSettings(rows, listOf("c")).map(ToolSetting::id))
    }

    @Test
    fun pickingASubToolChangesOnlyItsSetting() {
        var changed: AppSettings? = null
        val settings = AppSettings()
        toolSubtools(EditorTool.FILL, settings, { changed = it }, actions).first { it.key == FillSubTool.LEFTOVER_PEN.name }.onSelect()
        assertEquals(settings.copy(fillSubTool = FillSubTool.LEFTOVER_PEN), changed)
        var ruler: RulerToolMode? = null
        toolSubtools(EditorTool.RULER, settings, {}, ToolSubtoolActions({}, { ruler = it }, ShapeKind.RECTANGLE, {}, true))
            .first { it.key == RulerToolMode.CURVE.name }.onSelect()
        assertEquals(RulerToolMode.CURVE, ruler)
    }

    @Test
    fun theChipNamesTheCurrentSubTool() {
        val settings = AppSettings(fillSubTool = FillSubTool.ENCLOSE_AND_FILL)
        assertEquals("Enclose and fill", currentSubtoolLabel(EditorTool.FILL, settings, actions))
        assertEquals("包围并填充", currentSubtoolLabel(EditorTool.FILL, settings.copy(language = UiLanguage.SIMPLIFIED_CHINESE), actions))
        assertEquals("Text", currentSubtoolLabel(EditorTool.TEXT, settings, actions))
    }

    @Test
    fun fillShowsItsPinnedSettingsAndTheRestUnderMore() {
        val settings = AppSettings()
        val rows = toolSettings(EditorTool.FILL, ToolSettingsInput(settings, {}))
        val ids = rows.map(ToolSetting::id)
        val pins = settings.toolPropertyPins.pinned(EditorTool.FILL, ids)
        assertEquals(ToolPropertyPins.defaults(EditorTool.FILL), shownToolSettings(rows, pins).map(ToolSetting::id))
        assertTrue("Reference exclusions are offered under More", "ref.draft" in ids)
        assertEquals(ToolPropertyPins.defaults(EditorTool.FILL), contextBarSettings(rows, pins).map(ToolSetting::id))
    }

    @Test
    fun textAndRulerHaveRealSettings() {
        val settings = AppSettings()
        val text = toolSettings(EditorTool.TEXT, ToolSettingsInput(settings, {})).map(ToolSetting::id)
        assertTrue(text.containsAll(listOf(ToolPropertyPins.TEXT_FONT, ToolPropertyPins.TEXT_SIZE, ToolPropertyPins.TEXT_STYLE,
            ToolPropertyPins.TEXT_ALIGNMENT, ToolPropertyPins.TEXT_DIRECTION)))
        val ruler = toolSettings(EditorTool.RULER, ToolSettingsInput(settings.copy(rulerToolMode = RulerToolMode.POLYGON), {})).map(ToolSetting::id)
        assertTrue(ruler.containsAll(listOf(ToolPropertyPins.RULER_SNAP, ToolPropertyPins.RULER_SIDES)))
    }

    @Test
    fun aChangedTextSizeReachesTheSettings() {
        var changed: AppSettings? = null
        val rows = toolSettings(EditorTool.TEXT, ToolSettingsInput(AppSettings(), { changed = it }))
        rows.first { it.id == ToolPropertyPins.TEXT_SIZE }.value!!.onValue(60f)
        assertEquals(60f, changed!!.textTool.size)
    }

    @Test
    fun selectionSettingsFollowTheSubTool() {
        val wand = toolSettings(EditorTool.SELECT, ToolSettingsInput(AppSettings(selectionShape = SelectionShape.MAGIC_WAND), {})).map(ToolSetting::id)
        assertTrue(ToolPropertyPins.SELECT_TOLERANCE in wand && ToolPropertyPins.SELECT_GAP in wand)
        val lasso = toolSettings(EditorTool.SELECT, ToolSettingsInput(AppSettings(selectionShape = SelectionShape.FREEFORM), {})).map(ToolSetting::id)
        assertTrue(ToolPropertyPins.SELECT_MODE in lasso && "lasso.enclosed" in lasso)
        assertFalse(ToolPropertyPins.SELECT_TOLERANCE in lasso)
        val pixel = toolSettings(EditorTool.SELECT, ToolSettingsInput(AppSettings(), {}, pixelSizes = true)).map(ToolSetting::id)
        assertFalse("Pixel art moves by whole pixels", "select.interpolation" in pixel)
    }

    @Test
    fun aViewToolOffersItsOwnSettingsWhateverDrawingToolIsUnderIt() {
        fun ids(tool: EditorTool) = toolSettings(tool, ToolSettingsInput(AppSettings(), {})).map(ToolSetting::id)
        try {
            ViewToolSelection.pick(app.inkloom.settings.ViewToolKind.ROTATE)
            assertTrue("rotate.stops" in ids(EditorTool.PEN))
            assertEquals(ids(EditorTool.PEN), ids(EditorTool.SELECT))
            ViewToolSelection.pick(app.inkloom.settings.ViewToolKind.HAND)
            assertEquals(emptyList<String>(), ids(EditorTool.FILL))
        } finally { ViewToolSelection.clear() }
        assertTrue(ToolPropertyPins.TEXT_SIZE in ids(EditorTool.TEXT))
    }

    @Test
    fun theContextBarCarriesAtMostThreePinnedBars() {
        val rows = (1..5).map { index -> barSetting("bar$index", "Bar $index", ToolSettingValue(1f, 0f..2f, { "$it" }, {})) } +
            switchSetting("switch", "Switch", true) {}
        val pins = listOf("switch", "bar2", "bar1", "bar3", "bar4")
        assertEquals(listOf("bar2", "bar1", "bar3"), contextBarSettings(rows, pins).map(ToolSetting::id))
        val fixed = commandSetting("go", listOf("Go" to {}))
        assertEquals(listOf("bar1", "go"), shownToolSettings(rows + fixed, listOf("bar1")).map(ToolSetting::id))
    }
}
