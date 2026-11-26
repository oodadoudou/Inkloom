package app.inkloom

import app.inkloom.settings.EditorPanel
import app.inkloom.settings.EditorPanelLayout
import app.inkloom.settings.EditorPanelLayouts
import app.inkloom.settings.FloatingPanels
import app.inkloom.settings.PanelDropTarget
import app.inkloom.settings.PanelEdge
import app.inkloom.settings.PanelNode
import app.inkloom.settings.PanelRect

/**
 * The window groups shipped before the brush list and its settings were paired: Brushes with Sub
 * tools, Tool settings behind Layers. Panel-mechanics tests use it so they keep testing tabs.
 */
internal fun legacyPanelLayout(open: Set<EditorPanel> = emptySet()): EditorPanelLayout = EditorPanelLayout(open = open).let { layout ->
    layout.copy(floating = layout.floating.map { root ->
        when (root.node.id) {
            "brushes" -> FloatingPanels(PanelNode.Tabs("brushes", listOf(EditorPanel.BRUSHES, EditorPanel.SUBTOOLS)), PanelRect(720f, 12f, 340f, 600f))
            "layers" -> root.copy(node = PanelNode.Tabs("layers", listOf(EditorPanel.LAYERS, EditorPanel.PROPERTIES)))
            else -> root
        }
    })
}

/** One right-hand dock column of colours over layers, as the Painting workspace docks them. */
internal fun colorsOverLayersDock(): EditorPanelLayout = EditorPanelLayouts.move(
    EditorPanelLayouts.move(EditorPanelLayout(), "colors", null, PanelDropTarget("canvas", PanelEdge.RIGHT), PanelRect(0f, 0f, 320f, 300f)),
    "layers", null, PanelDropTarget("colors", PanelEdge.BOTTOM), PanelRect(0f, 0f, 320f, 400f),
).copy(open = setOf(EditorPanel.WHEEL, EditorPanel.LAYERS))
