package app.inkloom.ui

import app.inkloom.document.FlashBalloon
import app.inkloom.document.InkPage
import app.inkloom.document.LayerGenerator
import app.inkloom.settings.AppSettings

/**
 * CSP's Flash sub tools put a flash balloon, not a lines layer: on the selected balloon layer, or on a
 * new one as the balloon tool's How to add says.
 */
internal object FlashBalloonPlacement {
    /** [lines] are placed on the whole page, as lines layers are; the balloon is kept in whole-page fractions. */
    fun put(view: InkCanvasView, page: InkPage, activeLayerId: String, settings: AppSettings, lines: LayerGenerator.EffectLines, opacity: Float, bridge: EditorBridge?) {
        val balloon = FlashBalloon.of(lines, page.width, page.height, activeLayerId).copy(opacity = opacity.coerceIn(0f, 1f))
        fun put(element: app.inkloom.document.PageElement) { bridge?.putElement?.invoke(element) }
        val create = view.onStyledLayerCreationRequested
        if (create != null && BalloonLayerInsert.needsNewLayer(page, balloon, activeLayerId, settings.balloonTool)) {
            create(activeLayerId, BalloonLayerInsert.style(settings.balloonTool, settings.language, view.basicExpression)) { id -> view.post { put(balloon.copy(layerId = id)) } }
        } else put(balloon)
    }
}
