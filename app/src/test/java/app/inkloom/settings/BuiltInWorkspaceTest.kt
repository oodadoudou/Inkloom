package app.inkloom.settings

import org.junit.Assert.*
import org.junit.Test

class BuiltInWorkspaceTest {
    @Test fun studioStartsWithPopoversHiddenAndLeftControlsVisible() {
        val original=AppSettings(fingerDrawing=true,penSize=29f)
        val preset=BuiltInWorkspaces.snapshot(BuiltInWorkspace.STUDIO)
        val restored=preset.toolRail!!.applyTo(original)
        assertTrue(preset.layout.open.isEmpty());assertTrue(EditorPanelLayouts.isValid(preset.layout))
        assertEquals(ToolbarDock.LEFT,restored.toolbarDock);assertTrue(restored.verticalToolbar)
        assertTrue(restored.fingerDrawing);assertEquals(29f,restored.penSize)
    }
    @Test fun readingUsesTheSameTreeWithPagesDockedAndControlsHidden() {
        val preset=BuiltInWorkspaces.snapshot(BuiltInWorkspace.READING)
        assertEquals(setOf(EditorPanel.PAGES),preset.layout.open)
        assertTrue(EditorPanel.PAGES in EditorPanelLayouts.members(preset.layout.dock))
        assertFalse(preset.toolRail!!.visible)
    }
    @Test fun paintingDocksColorsAboveLayersBesideTheCanvasWithoutCoveringIt() {
        val preset=BuiltInWorkspaces.snapshot(BuiltInWorkspace.PAINTING)
        assertTrue(EditorPanelLayouts.isValid(preset.layout))
        // The colour wheel alone, as the colour chips open it; other colour palettes join as tabs when opened.
        assertEquals(setOf(EditorPanel.WHEEL,EditorPanel.LAYERS,EditorPanel.BRUSHES,EditorPanel.PROPERTIES), preset.layout.open)
        val docked=EditorPanelLayouts.members(preset.layout.dock)
        assertTrue(EditorPanel.WHEEL in docked);assertTrue(EditorPanel.LAYERS in docked)
        assertTrue(preset.toolRail!!.visible);assertTrue(preset.toolRail!!.vertical)
        val slots=EditorPanelLayouts.slots(preset.layout,1280f,700f)
        val canvas=slots.single { it.node is PanelNode.Canvas }.rect
        val colors=slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(EditorPanel.WHEEL)==true }.rect
        val layers=slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(EditorPanel.LAYERS)==true }.rect
        assertTrue("Panels sit right of the canvas",colors.x>=canvas.x+canvas.width-1f&&layers.x>=canvas.x+canvas.width-1f)
        assertTrue("Colors above layers",colors.y+colors.height<=layers.y+1f)
        assertTrue("The canvas keeps the larger part of the window",canvas.width>=640f)
    }

    /** Sub Tool palette over Tool property: one column left of the canvas, beside the rail docked on the left. */
    @Test fun paintingDocksTheBrushColumnBesideTheRail() {
        val preset=BuiltInWorkspaces.snapshot(BuiltInWorkspace.PAINTING)
        assertEquals(ToolbarDock.LEFT.name, preset.toolRail!!.dock)
        val brushes=rect(preset,EditorPanel.BRUSHES); val properties=rect(preset,EditorPanel.PROPERTIES); val page=canvas(preset)
        assertTrue("one column", kotlin.math.abs(brushes.x-properties.x)<1f && kotlin.math.abs(brushes.width-properties.width)<1f)
        assertTrue("brushes above Tool property", brushes.y+brushes.height<=properties.y+1f)
        assertTrue("left of the canvas", brushes.x+brushes.width<=page.x+1f)
        assertTrue("a narrow column", brushes.width<=360f)
    }

    private fun rect(preset: NamedPanelLayout, panel: EditorPanel) =
        EditorPanelLayouts.slots(preset.layout, 1280f, 700f).single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect
    private fun canvas(preset: NamedPanelLayout) = EditorPanelLayouts.slots(preset.layout, 1280f, 700f).single { it.node is PanelNode.Canvas }.rect

    @Test fun twoColumnDocksTwoColumnsLeftOfTheCanvasWithTheViewBarOnTop() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN)
        assertTrue(EditorPanelLayouts.isValid(preset.layout))
        val canvas = canvas(preset)
        val navigator = rect(preset, EditorPanel.NAVIGATOR); val layers = rect(preset, EditorPanel.LAYERS)
        val colors = rect(preset, EditorPanel.WHEEL); val brushes = rect(preset, EditorPanel.BRUSHES)
        assertTrue("all panels left of the canvas", listOf(navigator, layers, colors, brushes).all { it.right <= canvas.x + 1f })
        assertTrue("navigator over layers", navigator.bottom <= layers.y + 1f)
        assertTrue("colour over tools", colors.bottom <= brushes.y + 1f)
        assertTrue("navigator and layers outside, colour beside the canvas", layers.right <= colors.x + 1f)
        // The tools are in the toolbox, between the colours and the brushes; the rail is hidden and,
        // shown again, stands down the canvas's left side, as the view bar owns the top edge.
        val toolbox = rect(preset, EditorPanel.TOOLBOX)
        assertTrue("the toolbox is open", EditorPanel.TOOLBOX in preset.layout.open)
        assertTrue("colour over the toolbox over the brushes", colors.bottom <= toolbox.y + 1f && toolbox.bottom <= brushes.y + 1f)
        assertFalse("no tool rail", preset.toolRail!!.applyTo(AppSettings()).showToolbar)
        assertEquals(ToolbarDock.LEFT, preset.toolRail!!.applyTo(AppSettings()).toolbarDock)
        assertTrue(preset.toolRail!!.vertical)
        assertTrue("the canvas keeps most of the window", canvas.width >= 700f)
        val bar = rect(preset, EditorPanel.VIEW_BAR)
        assertTrue("the view bar is open", EditorPanel.VIEW_BAR in preset.layout.open)
        assertTrue("the view bar runs along the top of the canvas only", bar.bottom <= canvas.y + 1f && bar.x >= colors.right - 1f)
        assertTrue("the view bar is one row: ${bar.height}", bar.height <= 40f)
    }

    @Test fun twoColumnEndsTheMiddleColumnWithTheBrushSettingsAndStacksColourPalettesUnderTheWheel() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN)
        val properties = rect(preset, EditorPanel.PROPERTIES)
        assertFalse("the size dots are closed", EditorPanel.BRUSH_SIZE in preset.layout.open)
        assertEquals("the brush settings reach the bottom", 700f, properties.bottom, 1f)
        assertEquals(BuiltInWorkspaces.TWO_COLUMN_INNER, properties.width, 2f)
        // Opened from the Window menu they come back under the settings.
        val withSizes = preset.copy(layout = preset.layout.copy(open = preset.layout.open + EditorPanel.BRUSH_SIZE))
        assertTrue("sizes under the brush settings", rect(withSizes, EditorPanel.PROPERTIES).bottom <= rect(withSizes, EditorPanel.BRUSH_SIZE).y + 1f)
        // Each palette has its own place under the wheel, closed until its switch opens it.
        val tabs = mutableListOf<PanelNode.Tabs>()
        fun collect(node: PanelNode) { when (node) { is PanelNode.Tabs -> tabs += node; is PanelNode.Split -> { collect(node.first); collect(node.second) } else -> Unit } }
        collect(preset.layout.dock)
        BuiltInWorkspaces.STACKED_COLOR_PANELS.forEach { panel ->
            assertEquals("$panel alone", listOf(panel), tabs.single { panel in it.panels }.panels)
            assertFalse("$panel starts closed", panel in preset.layout.open)
        }
        val opened = preset.layout.copy(open = preset.layout.open + EditorPanel.SLIDERS + EditorPanel.MIX)
        val slots = EditorPanelLayouts.slots(opened, 1440f, 860f)
        fun at(panel: EditorPanel) = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect
        val wheel = at(EditorPanel.WHEEL); val sliders = at(EditorPanel.SLIDERS); val mix = at(EditorPanel.MIX)
        assertTrue("wheel, then sliders, then mixer", wheel.bottom <= sliders.y + 1f && sliders.bottom <= mix.y + 1f)
        assertTrue("toolbox still under the colours", mix.bottom <= at(EditorPanel.TOOLBOX).y + 1f)
        // One palette open: the wheel keeps most of the colour space.
        val one = EditorPanelLayouts.slots(preset.layout.copy(open = preset.layout.open + EditorPanel.SLIDERS), 1440f, 860f)
        fun inOne(panel: EditorPanel) = one.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect.height
        assertTrue("the wheel keeps most: ${inOne(EditorPanel.WHEEL)} vs ${inOne(EditorPanel.SLIDERS)}", inOne(EditorPanel.WHEEL) > inOne(EditorPanel.SLIDERS) * 1.4f)
        val closed = EditorPanelLayouts.slots(preset.layout, 1440f, 860f)
        fun tall(panel: EditorPanel) = closed.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect.height
        assertTrue("the layer list gets most of the left column", tall(EditorPanel.LAYERS) > tall(EditorPanel.NAVIGATOR) * 1.6f)
    }

    /**
     * On a 14" 2880 x 1800 pen display at 320 dpi, at its automatic interface size and at the larger
     * size the emulator measures, the middle column shows the brush's everyday settings whole, with
     * room for the wheel, every tool and four rows of brush tiles.
     */
    @Test fun twoColumnShowsTheEverydayBrushSettingsWholeOnAFourteenInchPenDisplay() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN)
        val dense = app.inkloom.ui.PanelMetrics.Dense
        val grip = EditorPanelLayouts.compactGripHeight
        val automatic = InterfaceScale.auto(density = 2f, xdpi = 242.6f, ydpi = 242.6f, smallestWidthDp = 900)
        assertEquals("the panel's own size", .75f, automatic, .001f)
        // The window below the 48 px status bar, at 2 px per dp times the interface size.
        listOf(automatic, .85f).forEach { scale ->
            val width = 2880f / (2f * scale); val height = (1800f - 48f) / (2f * scale)
            val slots = EditorPanelLayouts.slots(preset.layout, width, height)
            fun tall(panel: EditorPanel) = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect.height
            val settings = dense.settingsHeight(app.inkloom.ui.BrushSettingsRows, grip)
            assertTrue("at $scale the settings show ${app.inkloom.ui.BrushSettingsRows} rows: ${tall(EditorPanel.PROPERTIES)} < $settings",
                tall(EditorPanel.PROPERTIES) >= settings)
            val tiles = grip + 30f + 6f + 4 * app.inkloom.ui.PanelMetrics.BrushTileHeight.value + 3f
            assertTrue("at $scale four rows of brush tiles: ${tall(EditorPanel.BRUSHES)}", tall(EditorPanel.BRUSHES) >= tiles)
            // The compact toolbox is one even grid: every tool and the colour, as many across as fit.
            val toolbox = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(EditorPanel.TOOLBOX) == true }.rect
            val across = ((toolbox.width - 2f) / dense.toolButton.value).toInt()
            val buttons = ToolPaletteLayout.defaultEntries.count { it != ToolPaletteEntry.Separator } + 1
            val tools = grip + 4f + (buttons + across - 1) / across * dense.toolButton.value
            assertTrue("at $scale every tool: ${toolbox.height} < $tools", toolbox.height >= tools)
            assertTrue("at $scale no more than a row to spare under the tools: ${toolbox.height}", toolbox.height <= tools + 2 * dense.toolButton.value)
            assertTrue("at $scale the wheel and its row: ${tall(EditorPanel.WHEEL)}", tall(EditorPanel.WHEEL) >= 230f)
        }
    }

    @Test fun twoColumnIsCompactAndLeavesATabletMostOfTheWidth() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN)
        assertTrue("the compact style", preset.layout.compact)
        // A 14" tablet at 320 dpi is 1440 x 900 dp; the status bar and view bar take some height.
        val slots = EditorPanelLayouts.slots(preset.layout, 1440f, 860f)
        val canvas = slots.single { it.node is PanelNode.Canvas }.rect
        fun width(panel: EditorPanel) = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect.width
        assertEquals(BuiltInWorkspaces.TWO_COLUMN_OUTER, width(EditorPanel.NAVIGATOR), 2f)
        assertEquals(BuiltInWorkspaces.TWO_COLUMN_INNER, width(EditorPanel.WHEEL), 2f)
        assertTrue("the canvas keeps about three quarters: ${canvas.width}", canvas.width / 1440f >= .74f)
        assertTrue("compact docks have no header row", slots.none { it.column?.header != null })
        BuiltInWorkspace.entries.filter { it != BuiltInWorkspace.TWO_COLUMN }.forEach {
            assertFalse("$it keeps the usual style", BuiltInWorkspaces.snapshot(it).layout.compact)
        }
    }

    @Test fun photoshopStacksColorPropertiesAndLayersOnTheRightWithToolsLeft() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.PHOTOSHOP)
        assertTrue(EditorPanelLayouts.isValid(preset.layout))
        val canvas = canvas(preset)
        val colors = rect(preset, EditorPanel.WHEEL); val properties = rect(preset, EditorPanel.PROPERTIES); val layers = rect(preset, EditorPanel.LAYERS)
        assertTrue("right of the canvas", listOf(colors, properties, layers).all { it.x >= canvas.right - 1f })
        assertTrue("color, then properties, then layers", colors.bottom <= properties.y + 1f && properties.bottom <= layers.y + 1f)
        assertEquals(ToolbarDock.LEFT, preset.toolRail!!.applyTo(AppSettings()).toolbarDock)
        assertTrue(preset.toolRail!!.vertical)
    }

    @Test fun procreateDocksNothingAndKeepsSizeAndOpacityAtTheSide() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.PROCREATE)
        assertTrue(preset.layout.open.isEmpty())
        assertTrue(EditorPanelLayouts.members(preset.layout.dock).isEmpty())
        val restored = preset.toolRail!!.applyTo(AppSettings())
        assertFalse("Procreate's side column, not a context bar", restored.contextBar)
        assertTrue(restored.verticalToolbar)
    }

    @Test fun otherLayoutsUseTheContextBarAndLayoutsKeepItsPlace() {
        listOf(BuiltInWorkspace.STUDIO, BuiltInWorkspace.PAINTING, BuiltInWorkspace.TWO_COLUMN, BuiltInWorkspace.PHOTOSHOP).forEach { workspace ->
            assertTrue("$workspace", BuiltInWorkspaces.snapshot(workspace).toolRail!!.applyTo(AppSettings(contextBar = false)).contextBar)
        }
        val moved = AppSettings(contextBarXDp = 120f, contextBarYDp = -40f)
        val restored = ToolRailLayout.capture(moved).applyTo(AppSettings())
        assertEquals(120f, restored.contextBarXDp); assertEquals(-40f, restored.contextBarYDp)
        // A layout saved before the context bar existed decodes with it on, in its default place.
        val old = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(ToolRailLayout.serializer(),
            """{"visible":true,"vertical":true,"dock":"LEFT","xDp":16.0,"yDp":16.0}""")
        assertTrue(old.contextBar); assertEquals(0f, old.contextBarXDp)
    }

    @Test fun everyLayoutBringsBackTheBarsThatHideAllCleared() {
        val cleared = AppSettings(showToolbar = false, showToolOptions = false, showPanelRail = false)
        BuiltInWorkspace.entries.filterNot { it == BuiltInWorkspace.READING }.forEach { workspace ->
            val restored = BuiltInWorkspaces.snapshot(workspace).toolRail!!.applyTo(cleared)
            // The two-column layout has its tools and size in the middle column instead.
            if (workspace == BuiltInWorkspace.TWO_COLUMN) return@forEach
            assertTrue("$workspace tools", restored.showToolbar)
            assertTrue("$workspace tool options", restored.showToolOptions)
            assertTrue("$workspace panel rail", restored.showPanelRail)
        }
    }

    @Test fun savedLayoutsKeepThePanelRailSideAndHiddenBars() {
        val moved = AppSettings(panelRailLeft = true, showToolOptions = false, showPanelRail = false)
        val restored = ToolRailLayout.capture(moved).applyTo(AppSettings())
        assertTrue(restored.panelRailLeft); assertFalse(restored.showToolOptions); assertFalse(restored.showPanelRail)
        val old = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(ToolRailLayout.serializer(),
            """{"visible":true,"vertical":true,"dock":"LEFT","xDp":16.0,"yDp":16.0}""")
        assertTrue(old.toolOptions); assertTrue(old.panelRail); assertFalse(old.panelRailLeft)
    }
}
