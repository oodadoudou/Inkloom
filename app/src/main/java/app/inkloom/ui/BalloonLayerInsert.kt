package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.PageElement
import app.inkloom.document.WorkSettings
import app.inkloom.settings.BalloonInsert
import app.inkloom.settings.BalloonToolSettings
import app.inkloom.settings.ObjectKinds
import app.inkloom.settings.SelectableObject
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/** CSP's How to add and Toning for a balloon drawn with the balloon tools. */
internal object BalloonLayerInsert {
    /**
     * Whether [balloon], drawn while [layerId] is selected, gets a new balloon layer: always with
     * Create new layer, else when the selected layer is not a balloon layer. A balloon that takes in
     * a text stays on the text's layer (Combine with the text in the drawing area wins).
     */
    fun needsNewLayer(page: InkPage, balloon: PageElement.Balloon, layerId: String, settings: BalloonToolSettings): Boolean {
        if (balloon.textId != null) return false
        if (settings.insert == BalloonInsert.NEW_LAYER) return true
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return true
        return ObjectKinds.of(layer, page.elements) != SelectableObject.BALLOON
    }

    /** The new balloon layer: named Balloon, toned in gray with Toning, else in the canvas's basic expression colour. */
    fun style(settings: BalloonToolSettings, language: UiLanguage, basic: LayerExpressionMode?): (InkLayer) -> InkLayer = { layer ->
        val named = layer.copy(name = language.text("Balloon", "对白框"))
        if (settings.toning) named.copy(expressionColor = LayerExpressionColor(LayerExpressionMode.GRAY), toneEffect = LayerToneEffect())
        else WorkSettings.expressed(named, basic)
    }
}
