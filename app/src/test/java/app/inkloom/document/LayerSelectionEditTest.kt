package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

/** CSP: with several layers selected, opacity and blending mode go to all of them, as one undo step. */
class LayerSelectionEditTest {
    private val page = InkPage(layers = listOf(
        InkLayer(id = "paper", name = "Paper", role = LayerRole.BACKGROUND),
        InkLayer(id = "a", name = "A", opacity = .8f),
        InkLayer(id = "b", name = "B", opacity = .6f, blendMode = LayerBlendMode.SCREEN),
        InkLayer(id = "locked", name = "Locked", locked = true),
    ))

    @Test fun opacityAndBlendGoToEverySelectedLayerAndUndoTogether() {
        val targets = LayerSelectionEdit.targets(page, "a", setOf("b", "locked", "paper"))
        assertEquals(listOf("a", "b"), targets.map { it.id })
        val opacity = LayerSelectionEdit("a", targets.map { LayerOpacityEdit(it.id, it.opacity, .3f) })
        val after = opacity.apply(page)!!
        assertEquals(listOf(.3f, .3f), after.layers.filter { it.id in setOf("a", "b") }.map { it.opacity })
        assertEquals(page, opacity.apply(after, undo = true))
        val blend = LayerSelectionEdit("a", targets.map { LayerBlendEdit(it.id, it.blendMode, LayerBlendMode.MULTIPLY) })
        assertEquals(setOf(LayerBlendMode.MULTIPLY), blend.apply(page)!!.layers.filter { it.id in setOf("a", "b") }.map { it.blendMode }.toSet())
    }
}
