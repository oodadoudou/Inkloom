package app.inkloom.settings

/**
 * The brush pop-up's pin: it becomes the Brushes window, opened where the pop-up was and kept
 * there as a placed window, so it stays open while drawing.
 */
object BrushPopupPin {
    /**
     * [layout] with the floating window holding the brushes moved to ([x], [y]) dp of a workspace
     * [areaWidth] by [areaHeight] (its size kept) and marked placed. A docked Brushes palette stays
     * in its dock and the layout is returned unchanged.
     */
    fun pinned(layout: EditorPanelLayout, x: Float, y: Float, areaWidth: Float, areaHeight: Float): EditorPanelLayout {
        val root = layout.floating.firstOrNull { EditorPanel.BRUSHES in EditorPanelLayouts.members(it.node) } ?: return layout
        val rect = root.rect.copy(x = x, y = y).placedWithin(areaWidth, areaHeight)
        return layout.copy(
            floating = layout.floating.map { if (it === root) it.copy(rect = rect) else it },
            placed = layout.placed + EditorPanelLayouts.members(root.node),
            minimized = layout.minimized - root.node.id,
        )
    }
}
