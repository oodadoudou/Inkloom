package app.inkloom.settings

/**
 * The brush list and the current brush's settings live in one window by default, list above
 * settings, as Clip Studio Paint's Tool Group and Tool Settings palettes and Procreate's brush
 * library with its studio do. Opening the brushes opens their settings beside them.
 */
object BrushPanelPairing {
    const val WINDOW_ID = "brushes"
    const val LIST_ID = "brushes-list"
    const val SETTINGS_ID = "brushes-settings"
    const val LAYERS_ID = "layers"
    /** Share of the window the list keeps; the settings take the rest. */
    const val LIST_FRACTION = .6f
    val defaultRect = PanelRect(720f, 12f, 340f, 680f)

    /** The window size of the layout shipped before the pairing; an untouched one is upgraded. */
    private val legacyBrushesSize = 340f to 600f
    private val legacyBrushes = listOf(EditorPanel.BRUSHES, EditorPanel.SUBTOOLS)
    private val legacyLayers = listOf(EditorPanel.LAYERS, EditorPanel.PROPERTIES)

    fun defaultWindow(): FloatingPanels = FloatingPanels(pairedNode(EditorPanel.BRUSHES), defaultRect)

    private fun pairedNode(active: EditorPanel): PanelNode.Split = PanelNode.Split(WINDOW_ID, horizontal = false, fraction = LIST_FRACTION,
        first = PanelNode.Tabs(LIST_ID, legacyBrushes, active.takeIf { it in legacyBrushes } ?: EditorPanel.BRUSHES),
        second = PanelNode.Tabs(SETTINGS_ID, listOf(EditorPanel.PROPERTIES)))

    /**
     * Panels that open with [panel]: the settings, when they sit in their own pane of the same
     * window or dock column as the brushes. Panels behind a tab of the same group stay as they are.
     */
    fun companions(layout: EditorPanelLayout, panel: EditorPanel): Set<EditorPanel> {
        if (panel != EditorPanel.BRUSHES) return emptySet()
        val brushes = owner(layout, EditorPanel.BRUSHES) ?: return emptySet()
        val settings = owner(layout, EditorPanel.PROPERTIES) ?: return emptySet()
        if (brushes.id == settings.id) return emptySet()
        val sameWindow = layout.floating.any { root ->
            EditorPanelLayouts.find(root.node, brushes.id) != null && EditorPanelLayouts.find(root.node, settings.id) != null
        }
        val brushColumn = EditorPanelLayouts.column(layout, brushes.id)
        val sameColumn = brushColumn != null && brushColumn.id == EditorPanelLayouts.column(layout, settings.id)?.id
        return if (sameWindow || sameColumn) setOf(EditorPanel.PROPERTIES) else emptySet()
    }

    /**
     * [layout] with [panel] opened or closed. Its [companions] open with it; they close with it only
     * from a floating window, so a docked settings pane stays for the other tools.
     */
    fun withOpen(layout: EditorPanelLayout, panel: EditorPanel, open: Boolean): EditorPanelLayout {
        val companions = companions(layout, panel)
        val floating = layout.floating.any { root -> panel in EditorPanelLayouts.members(root.node) }
        val next = when {
            open -> layout.open + panel + companions
            floating -> layout.open - panel - companions
            else -> layout.open - panel
        }
        return if (next == layout.open) layout else layout.copy(open = next)
    }

    /**
     * A layout still holding the old defaults untouched (Brushes with Sub tools in one window, Tool
     * settings behind Layers, none of them moved or resized) gets the paired window. Anything the
     * user arranged is returned unchanged.
     */
    fun upgraded(layout: EditorPanelLayout): EditorPanelLayout {
        val brushes = layout.floating.firstOrNull { it.node.id == WINDOW_ID } ?: return layout
        val layers = layout.floating.firstOrNull { it.node.id == LAYERS_ID } ?: return layout
        val brushTabs = brushes.node as? PanelNode.Tabs ?: return layout
        val layerTabs = layers.node as? PanelNode.Tabs ?: return layout
        val untouched = brushTabs.panels == legacyBrushes && layerTabs.panels == legacyLayers &&
            (brushes.rect.width to brushes.rect.height) == legacyBrushesSize &&
            (legacyBrushes + legacyLayers).none { it in layout.placed } && WINDOW_ID !in layout.minimized &&
            !usesId(layout, LIST_ID) && !usesId(layout, SETTINGS_ID)
        if (!untouched) return layout
        val window = brushes.copy(node = pairedNode(brushTabs.active), rect = brushes.rect.copy(height = defaultRect.height))
        val layersOnly = layers.copy(node = PanelNode.Tabs(LAYERS_ID, listOf(EditorPanel.LAYERS)))
        val open = if (EditorPanel.BRUSHES in layout.open) layout.open + EditorPanel.PROPERTIES else layout.open
        return layout.copy(open = open, floating = layout.floating.map { root ->
            when (root.node.id) { WINDOW_ID -> window; LAYERS_ID -> layersOnly; else -> root }
        })
    }

    private fun owner(layout: EditorPanelLayout, panel: EditorPanel): PanelNode.Tabs? {
        fun search(node: PanelNode): PanelNode.Tabs? = when (node) {
            is PanelNode.Tabs -> node.takeIf { panel in it.panels }
            is PanelNode.Split -> search(node.first) ?: search(node.second)
            else -> null
        }
        return search(layout.dock) ?: layout.floating.firstNotNullOfOrNull { search(it.node) }
    }

    private fun usesId(layout: EditorPanelLayout, id: String): Boolean = EditorPanelLayouts.node(layout, id) != null
}
