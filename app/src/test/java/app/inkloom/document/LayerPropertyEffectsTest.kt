package app.inkloom.document

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LayerPropertyEffectsTest {
    private val effects = LayerPropertyEffects(
        border = LayerBorderEffect.Edge(6f, 0xFF112233),
        tone = LayerToneEffect(85f, 30f, ToneDotShape.LINE),
        expression = LayerExpressionColor(LayerExpressionMode.MONOCHROME, .4f),
    )

    @Test fun layersWrittenBeforeLayerPropertiesLoadWithoutEffects() {
        val old = Json.decodeFromString<InkLayer>("""{"id":"ink","name":"Ink","opacity":0.5}""")
        assertNull(old.borderEffect)
        assertNull(old.toneEffect)
        assertNull(old.expressionColor)
        assertTrue(old.propertyEffects.isEmpty)
        assertFalse(old.hasPropertyEffects())
    }

    @Test fun everyEffectRoundTripsThroughTheDocumentFormat() {
        val layer = InkLayer(id = "ink", name = "Ink").withPropertyEffects(effects)
        val json = Json.encodeToString(layer)
        assertTrue(json.contains("\"edge\""))
        assertEquals(layer, Json.decodeFromString<InkLayer>(json))
        val watercolor = layer.copy(borderEffect = LayerBorderEffect.Watercolor(8f, .7f, .6f))
        assertEquals(watercolor, Json.decodeFromString<InkLayer>(Json.encodeToString(watercolor)))
        assertEquals(LayerToneEffect(), Json.decodeFromString<LayerToneEffect>("{}"))
        assertEquals(LayerBorderEffect.Edge(), Json.decodeFromString<LayerBorderEffect>("""{"type":"edge"}"""))
    }

    @Test fun editIsOneUndoableStepAndRejectsStaleState() {
        val page = InkPage(layers = listOf(InkLayer(id = "ink", name = "Ink")))
        val edit = LayerPropertyEffectsEdit("ink", LayerPropertyEffects(), effects)
        assertFalse(edit.isNoOp)
        val applied = requireNotNull(edit.apply(page))
        assertEquals(effects, applied.layers.single().propertyEffects)
        assertEquals(page, edit.apply(applied, undo = true))
        assertNull("stale redo", edit.apply(applied))
        assertNull("stale undo", edit.apply(page, undo = true))
        assertTrue(LayerPropertyEffectsEdit("ink", effects, effects).isNoOp)
    }

    @Test fun foldersTakeEffectsUnlessThroughAndAdjustmentsNever() {
        val folder = InkLayer(id = "folder", name = "Folder", role = LayerRole.FOLDER)
        assertTrue(folder.canHavePropertyEffects())
        assertFalse(folder.copy(passThrough = true).canHavePropertyEffects())
        assertFalse(InkLayer(id = "a", name = "A", role = LayerRole.ADJUSTMENT).canHavePropertyEffects())
        assertTrue(InkLayer(id = "p", name = "P").canHavePropertyEffects())
        val through = InkPage(layers = listOf(folder.copy(passThrough = true)))
        assertNull(LayerPropertyEffectsEdit("folder", LayerPropertyEffects(), effects).apply(through))
    }

    @Test fun foldersClipToTheLayerBelowButThroughFoldersDoNot() {
        val base = InkLayer(id = "base", name = "Base")
        val folder = InkLayer(id = "folder", name = "Shading", role = LayerRole.FOLDER)
        val child = InkLayer(id = "child", name = "Child", parentId = folder.id)
        assertTrue(folder.canClipToBelow())
        val page = InkPage(layers = listOf(base, folder, child))
        val clipped = requireNotNull(LayerClippingEdit(folder.id, false, true).apply(page))
        assertTrue(clipped.layers.single { it.id == folder.id }.clippedToBelow)
        assertFalse("a clipped folder cannot become Through", LayerGroupPolicy.canPassThrough(clipped.layers, folder.id))
        val through = folder.copy(passThrough = true)
        assertFalse(through.canClipToBelow())
        assertNull(LayerClippingEdit(folder.id, false, true).apply(page.copy(layers = listOf(base, through, child))))
    }

    @Test fun mergingBakesEffectsIntoThePixelsAndDropsTheProperties() {
        val lower = InkLayer(id = "lower", name = "Lower").withPropertyEffects(effects)
        val upper = InkLayer(id = "upper", name = "Upper").withPropertyEffects(effects)
        val plan = requireNotNull(RasterLayerMerge.plan(InkPage(layers = listOf(lower, upper)),
            RasterLayerMergeRequest(RasterLayerMergeOperation.MERGE_DOWN, primaryLayerId = "upper")).plan)
        assertTrue(plan.resultPrototype.propertyEffects.isEmpty)
        assertEquals(effects, plan.renderPage.layers.single { it.id == "upper" }.propertyEffects)
    }

    @Test fun pigmentOptionsAreOffInOlderDocumentsAndRoundTrip() {
        assertFalse((Json.decodeFromString<LayerBorderEffect>("""{"type":"watercolor","rangePx":8}""") as LayerBorderEffect.Watercolor).vivid)
        assertEquals(0f, Json.decodeFromString<LayerPaperTexture>("""{"strength":0.4,"scalePercent":120}""").granulation, 0f)
        val layer = InkLayer(id = "ink", name = "Ink").withPropertyEffects(LayerPropertyEffects(
            border = LayerBorderEffect.Watercolor(vivid = true), paper = LayerPaperTexture(.3f, 80f, .6f)))
        assertEquals(layer, Json.decodeFromString<InkLayer>(Json.encodeToString(layer)))
    }

    @Test fun theOtherSwitchesKeepThePigmentOptions() {
        val on = LayerSwitches.toggleVividEdge(LayerSwitches.toggleWatercolorEdge(LayerPropertyEffects()))
        assertTrue((LayerSwitches.watercolorEdge(on, 20f, .7f).border as LayerBorderEffect.Watercolor).vivid)
        assertFalse((LayerSwitches.toggleVividEdge(on).border as LayerBorderEffect.Watercolor).vivid)
        val grained = LayerSwitches.texture(LayerPropertyEffects(), .5f, 100f, granulation = .8f)
        assertEquals(LayerPaperTexture(.2f, 60f, .8f), LayerSwitches.texture(grained, .2f, 60f).paper)
        assertNull("no watercolor edge, nothing to make vivid", LayerSwitches.toggleVividEdge(LayerPropertyEffects()).border)
    }
}
