package app.inkloom.settings

/** Presets use the same tree and rail model as saved layouts. */
enum class BuiltInWorkspace {
    STUDIO, READING, PAINTING,
    /** For painters coming from other apps: their default layouts, on the same panels. */
    TWO_COLUMN, PHOTOSHOP, PROCREATE,
}

object BuiltInWorkspaces {
    /** Below this window width (dp) a fresh install keeps the Layers dock as icons, so the page stays drawable. */
    const val ICON_DOCK_BELOW_DP = 600f

    /** The view bar docked along the top: one row of 32 dp buttons. */
    const val VIEW_BAR_HEIGHT = EditorPanelLayouts.barHeight

    /**
     * The two-column layout's columns, dp: narrow, so the canvas keeps about three quarters of a 14"
     * tablet (1440 dp wide at 320 dpi), and still wide enough for a pen (about 33 and 40 mm there).
     */
    const val TWO_COLUMN_OUTER = 160f
    const val TWO_COLUMN_INNER = 190f

    /** The colour palettes the two-column layout stacks under its wheel, top to bottom. */
    val STACKED_COLOR_PANELS = listOf(EditorPanel.SLIDERS, EditorPanel.PALETTES, EditorPanel.MIX, EditorPanel.NEARBY,
        EditorPanel.INTERMEDIATE_BAR, EditorPanel.SCRATCH)

    /**
     * The layout of a fresh install: the tablet Studio layout docks the Layer palette, so Layers sits
     * docked on the right, open; on a phone the dock shows as icons. Saved layouts never get this.
     */
    fun freshInstall(windowWidthDp: Float): EditorPanelLayout {
        val defaults = EditorPanelLayout()
        val docked = EditorPanelLayouts.move(defaults, BrushPanelPairing.LAYERS_ID, null, PanelDropTarget("canvas", PanelEdge.RIGHT), PanelRect(0f, 0f, 280f, 600f))
        val opened = docked.copy(open = docked.open + EditorPanel.LAYERS)
        return if (windowWidthDp >= ICON_DOCK_BELOW_DP) opened else EditorPanelLayouts.setDockDisplay(opened, BrushPanelPairing.LAYERS_ID, DockDisplay.ICONS)
    }

    /**
     * Takes the colour palettes out of the colour tabs and stacks them one under another below the
     * wheel, closed, so the wheel's switches can show any of them at once. The wheel keeps most of
     * the height when one opens.
     */
    private fun EditorPanelLayout.withFraction(splitId: String, fraction: Float): EditorPanelLayout =
        EditorPanelLayouts.update(this, splitId) { (it as? PanelNode.Split)?.copy(fraction = fraction) ?: it }

    private fun stackedColors(layout: EditorPanelLayout): EditorPanelLayout {
        var result = layout
        var above = "colors"
        var upper = EditorPanel.WHEEL
        STACKED_COLOR_PANELS.forEachIndexed { index, panel ->
            val split = "split-${result.nextId}"
            val source = EditorPanelLayouts.tabsIdOf(result, panel) ?: return@forEachIndexed
            result = EditorPanelLayouts.move(result, source, panel, PanelDropTarget(above, PanelEdge.BOTTOM), PanelRect(0f, 0f, TWO_COLUMN_INNER, 120f))
            (if (index == 0) .68f else stackFraction(upper, panel))?.let { result = result.withFraction(split, it) }
            above = EditorPanelLayouts.tabsIdOf(result, panel) ?: above
            upper = panel
        }
        return result
    }

    /** The upper palette's share when [lower] stacks under [upper]: the intermediate bar is one row, so it takes little. */
    private fun stackFraction(upper: EditorPanel, lower: EditorPanel): Float? = when {
        lower == EditorPanel.INTERMEDIATE_BAR -> .75f
        upper == EditorPanel.INTERMEDIATE_BAR -> .25f
        else -> null
    }

    /**
     * A stacked palette that a compact column does not hold yet, as one added after the layout was
     * saved, joins the column under the lowest palette it holds when its switch turns it on.
     */
    fun intoColorStack(layout: EditorPanelLayout, panel: EditorPanel): EditorPanelLayout {
        if (!layout.compact || panel !in STACKED_COLOR_PANELS) return layout
        fun docked(of: EditorPanel) = EditorPanelLayouts.tabsIdOf(layout, of)?.takeIf { EditorPanelLayouts.find(layout.dock, it) != null }
        val source = EditorPanelLayouts.tabsIdOf(layout, panel) ?: return layout
        if (docked(panel) != null) return layout
        val upper = (listOf(EditorPanel.WHEEL) + STACKED_COLOR_PANELS).lastOrNull { it != panel && docked(it) != null } ?: return layout
        val split = "split-${layout.nextId}"
        val moved = EditorPanelLayouts.move(layout, source, panel, PanelDropTarget(docked(upper)!!, PanelEdge.BOTTOM), PanelRect(0f, 0f, TWO_COLUMN_INNER, 120f))
        return stackFraction(upper, panel)?.let { moved.withFraction(split, it) } ?: moved
    }

    /**
     * [layout] with the brush sizes under the brush's settings closed and their height given to the
     * brush tiles; the settings keep theirs. Unchanged where the sizes are not open in that place.
     */
    fun withoutSizes(layout: EditorPanelLayout): EditorPanelLayout {
        if (EditorPanel.BRUSH_SIZE !in layout.open) return layout
        val sizes = EditorPanelLayouts.tabsIdOf(layout, EditorPanel.BRUSH_SIZE)
        fun above(node: PanelNode): PanelNode.Split? = (node as? PanelNode.Split)?.let { split ->
            split.takeIf { !it.horizontal && it.first.id == BrushPanelPairing.WINDOW_ID && it.second.id == sizes } ?: above(split.first) ?: above(split.second)
        }
        val column = above(layout.dock) ?: return layout
        val brushes = column.first as? PanelNode.Split ?: return layout
        return layout.withFraction(brushes.id, 1f - (1f - brushes.fraction) * column.fraction).copy(open = layout.open - EditorPanel.BRUSH_SIZE)
    }

    fun snapshot(workspace: BuiltInWorkspace): NamedPanelLayout {
        val defaults = EditorPanelLayout()
        val layout = when (workspace) {
            BuiltInWorkspace.READING ->
                EditorPanelLayouts.move(defaults, "pages", null, PanelDropTarget("canvas", PanelEdge.LEFT), PanelRect(0f, 0f, 220f, 700f))
                    .copy(open = setOf(EditorPanel.PAGES))
            // Colors above layers in a docked right-hand column, so neither covers
            // the page; the brush list over the brush's settings docked on the left, as the Tool
            // Group over Tool Settings.
            BuiltInWorkspace.PAINTING -> {
                val colors = EditorPanelLayouts.move(defaults, "colors", null, PanelDropTarget("canvas", PanelEdge.RIGHT), PanelRect(0f, 0f, 320f, 300f))
                val layers = EditorPanelLayouts.move(colors, "layers", null, PanelDropTarget("colors", PanelEdge.BOTTOM), PanelRect(0f, 0f, 320f, 400f))
                EditorPanelLayouts.move(layers, BrushPanelPairing.WINDOW_ID, null, PanelDropTarget("canvas", PanelEdge.LEFT), PanelRect(0f, 0f, 260f, 700f))
                    // The colour wheel, as the colour chips open it, plus layers; other colour palettes join as tabs.
                    .copy(open = setOf(EditorPanel.WHEEL, EditorPanel.LAYERS, EditorPanel.BRUSHES, EditorPanel.PROPERTIES))
            }
            // Two columns left of the canvas: navigator over layers outside; colour, toolbox and
            // brush tiles with their settings beside the canvas; the view bar along the top of the
            // canvas only.
            BuiltInWorkspace.TWO_COLUMN -> {
                val navigator = EditorPanelLayouts.move(defaults, "navigator", null, PanelDropTarget("canvas", PanelEdge.LEFT), PanelRect(0f, 0f, TWO_COLUMN_OUTER, 260f))
                // The navigator with its zoom and angle rows needs about 280 dp; the layers get the rest.
                val layers = EditorPanelLayouts.move(navigator, "layers", null, PanelDropTarget("navigator", PanelEdge.BOTTOM), PanelRect(0f, 0f, TWO_COLUMN_OUTER, 440f))
                    .withFraction("split-${navigator.nextId}", .33f)
                val colors = EditorPanelLayouts.move(layers, "colors", null, PanelDropTarget("canvas", PanelEdge.LEFT), PanelRect(0f, 0f, TWO_COLUMN_INNER, 300f))
                // The middle column of a 14" pen display (about 1030 dp tall at its interface size)
                // as colour 240, the toolbox's grid 150, three rows of brush tiles 185, the brush's
                // everyday settings 360 and two rows of sizes 88, each about as tall as what it
                // shows, as a third of it goes to the settings in the painting app it follows. The
                // sizes start closed and the tiles have their height (withoutSizes). The splits
                // keep those shares; the tiles and the settings scroll when they get less.
                val tools = EditorPanelLayouts.move(colors, BrushPanelPairing.WINDOW_ID, null, PanelDropTarget("colors", PanelEdge.BOTTOM), PanelRect(0f, 0f, TWO_COLUMN_INNER, 400f))
                    .withFraction("split-${colors.nextId}", .38f)
                val toolbox = EditorPanelLayouts.move(tools, "toolbox", null, PanelDropTarget("colors", PanelEdge.BOTTOM), PanelRect(0f, 0f, TWO_COLUMN_INNER, 130f))
                    .withFraction("split-${tools.nextId}", .615f)
                // Brush sizes as dots, opened from the Window menu: two rows under the settings, the rest scroll.
                val sizes = EditorPanelLayouts.move(toolbox, "brush-size", null, PanelDropTarget(BrushPanelPairing.WINDOW_ID, PanelEdge.BOTTOM), PanelRect(0f, 0f, TWO_COLUMN_INNER, 96f))
                    .withFraction("split-${toolbox.nextId}", .861f)
                    // Three rows of tiles over the settings, which get the rest.
                    .withFraction(BrushPanelPairing.WINDOW_ID, .338f)
                withoutSizes(EditorPanelLayouts.move(stackedColors(sizes), "view-bar", null, PanelDropTarget("canvas", PanelEdge.TOP), PanelRect(0f, 0f, 720f, VIEW_BAR_HEIGHT))
                    .copy(open = setOf(EditorPanel.NAVIGATOR, EditorPanel.LAYERS, EditorPanel.WHEEL, EditorPanel.TOOLBOX, EditorPanel.BRUSHES,
                        EditorPanel.PROPERTIES, EditorPanel.BRUSH_SIZE, EditorPanel.VIEW_BAR), compact = true))
            }
            // Photoshop's Essentials: tools down the left; one column on the right with Color, then
            // Properties, then Layers.
            BuiltInWorkspace.PHOTOSHOP -> {
                val colors = EditorPanelLayouts.move(defaults, "colors", null, PanelDropTarget("canvas", PanelEdge.RIGHT), PanelRect(0f, 0f, 300f, 260f))
                val layers = EditorPanelLayouts.move(colors, "layers", null, PanelDropTarget("colors", PanelEdge.BOTTOM), PanelRect(0f, 0f, 300f, 420f))
                EditorPanelLayouts.move(layers, BrushPanelPairing.SETTINGS_ID, null, PanelDropTarget("layers", PanelEdge.TOP), PanelRect(0f, 0f, 300f, 200f))
                    .copy(open = setOf(EditorPanel.WHEEL, EditorPanel.PROPERTIES, EditorPanel.LAYERS))
            }
            // Procreate: nothing docked; the tools run across the top and layers and colour open on demand.
            BuiltInWorkspace.PROCREATE -> defaults
            BuiltInWorkspace.STUDIO -> defaults
        }
        val rail = when (workspace) {
            // The tools are in the middle column's toolbox and the panels are docked, so neither the
            // tool rail, its floating tool options nor the panel rail show. Shown again from the View
            // menu, the rail stands down the canvas's left side, as the view bar owns the top.
            BuiltInWorkspace.TWO_COLUMN ->
                ToolRailLayout(visible = false, vertical = true, dock = ToolbarDock.LEFT.name, xDp = 16f, yDp = 16f,
                    toolOptions = false, panelRail = false)
            // Procreate keeps size and opacity in a column at the side rather than a context bar.
            BuiltInWorkspace.PROCREATE ->
                ToolRailLayout(visible = true, vertical = true, dock = ToolbarDock.LEFT.name, xDp = 16f, yDp = 16f, contextBar = false)
            else -> ToolRailLayout(visible = workspace != BuiltInWorkspace.READING, vertical = true, dock = ToolbarDock.LEFT.name, xDp = 16f, yDp = 16f)
        }
        return NamedPanelLayout(workspace.name, layout, rail)
    }
}
