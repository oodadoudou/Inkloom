package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LayerStyleTest {
    private val layer = InkLayer(id = "a", name = "Lines")
    private val page = InkPage(layers = listOf(InkLayer(id = "below", name = "Below"), layer, InkLayer(id = "above", name = "Above")))

    @Test fun `a new layer takes the dialog's name, expression colour and blending mode`() {
        val styled = LayerStyle("Shadows", LayerExpressionMode.GRAY, LayerBlendMode.MULTIPLY).applied(layer)
        assertEquals("Shadows", styled.name)
        assertEquals(LayerExpressionMode.GRAY, styled.expressionColor?.mode)
        assertEquals(LayerBlendMode.MULTIPLY, styled.blendMode)
        // A blank name keeps the one the layer was given; folders have no expression colour.
        assertEquals("Lines", LayerStyle("  ", null).applied(layer).name)
        assertNull(LayerStyle("F", LayerExpressionMode.MONOCHROME).applied(InkLayer(name = "Folder", role = LayerRole.FOLDER)).expressionColor)
    }

    @Test fun `convert layer with keep original leaves the original unchanged just below`() {
        val style = LayerStyle("Gray lines", LayerExpressionMode.GRAY)
        val kept = LayerConvert.toRaster(page, "a", style, keepOriginal = true) { "copy" }
        assertEquals(listOf("below", "copy", "a", "above"), kept.layers.map { it.id })
        assertEquals("Lines", kept.layers[1].name)
        assertNull(kept.layers[1].expressionColor)
        assertEquals("Gray lines", kept.layers[2].name)
        val converted = LayerConvert.toRaster(page, "a", style, keepOriginal = false)
        assertEquals(listOf("below", "a", "above"), converted.layers.map { it.id })
    }
}
