package app.inkloom.document

import app.inkloom.engine.v5.composite.PixelGroupProjectionCache
import app.inkloom.engine.v5.composite.PixelLayerEffects
import app.inkloom.engine.v5.composite.PixelLayerProjectionInput
import app.inkloom.engine.v5.composite.PixelProjectionNode
import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The layer palette's effects, Texture and Watercolor edge: shown and composited only, undoable and saved. */
class LayerEffectsTest {
    private val size = 64
    private val red = 0xffff0000.toInt()

    /** A layer painted red over its left half (x < 32); the right half is empty. */
    private fun leftHalf() = PixelTileSurface(size, size).also { surface ->
        surface.beginWrite("left half").run {
            for (y in 0 until size) for (x in 0 until size / 2) setPixel(x, y, red)
            commit().close()
        }
    }

    /** The layer as the editor composites it, with its layer effects at page scale. */
    private fun composite(layer: InkLayer, pixels: PixelTileSurface): IntArray {
        val effects = PixelLayerEffects.of(layer.propertyEffects, 300f, 1f)
        val result = PixelGroupProjectionCache(size, size)
            .update(listOf(PixelProjectionNode.Paint(PixelLayerProjectionInput(layer.id, pixels.snapshot(), effects = effects)))).snapshot
        return IntArray(size * size) { result.pixelAt(it % size, it / size) }
    }

    private fun alpha(argb: Int) = argb ushr 24 and 255
    private fun red(argb: Int) = argb ushr 16 and 255

    private fun withEffects(layer: InkLayer, change: (LayerPropertyEffects) -> LayerPropertyEffects): InkLayer =
        layer.withPropertyEffects(change(layer.propertyEffects))

    @Test fun withTheEffectsOffTheLayerCompositesExactlyAsBefore() {
        val pixels = leftHalf()
        val plain = InkLayer(id = "ink", name = "Ink")
        val before = composite(plain, pixels)
        assertEquals("unchanged paint", red, before[10 * size + 10])

        // Switched on and off again, each effect leaves nothing behind.
        val roundTrip = withEffects(withEffects(plain) { LayerSwitches.toggleWatercolorEdge(LayerSwitches.toggleTexture(it)) }) {
            LayerSwitches.toggleWatercolorEdge(LayerSwitches.toggleTexture(it))
        }
        assertEquals(plain, roundTrip)
        assertNull("no effects, no effect pass", PixelLayerEffects.of(roundTrip.propertyEffects, 300f, 1f))
        assertTrue("every pixel the same", before.contentEquals(composite(roundTrip, pixels)))

        // Strength 0 is as good as off.
        val faint = withEffects(plain) { LayerSwitches.texture(it, 0f, 100f) }
        assertTrue(before.contentEquals(composite(faint, pixels)))
    }

    @Test fun textureThinsThePaintInThePapersPitsAndLeavesTheLayerAlone() {
        val pixels = leftHalf()
        val plain = InkLayer(id = "ink", name = "Ink")
        val before = composite(plain, pixels)
        val textured = withEffects(plain, LayerSwitches::toggleTexture)
        assertEquals(LayerPaperTexture(), textured.paperTexture)
        val shown = composite(textured, pixels)

        val inside = (0 until size).flatMap { y -> (0 until size / 2).map { x -> shown[y * size + x] } }
        assertTrue("some of the paint is thinned", inside.any { alpha(it) < 200 })
        assertTrue("the paper's tooth keeps some paint whole", inside.any { alpha(it) == 255 })
        assertTrue("never thinner than the strength allows", inside.all { alpha(it) >= 127 })
        assertTrue("empty pixels stay empty", (0 until size).all { y -> (size / 2 until size).all { x -> shown[y * size + x] == 0 } })
        assertTrue("the layer's own pixels never change", (0 until size).all { y -> pixels.pixelAt(5, y) == red })

        // Stronger texture removes more; a different scale moves the grain.
        val meanAlpha = { values: IntArray -> (0 until size).sumOf { y -> (0 until size / 2).sumOf { x -> alpha(values[y * size + x]) } } }
        val strong = composite(withEffects(plain) { LayerSwitches.texture(it, 1f, 100f) }, pixels)
        assertTrue(meanAlpha(strong) < meanAlpha(shown))
        assertTrue(meanAlpha(shown) < meanAlpha(before))
        val coarse = composite(withEffects(plain) { LayerSwitches.texture(it, .5f, 300f) }, pixels)
        assertNotEquals(shown.toList(), coarse.toList())
    }

    /** Straight (not premultiplied) red of a pixel. */
    private fun straightRed(argb: Int) = if (alpha(argb) == 0) 0 else red(argb) * 255 / alpha(argb)

    @Test fun watercolorEdgeMakesTheRimOfThePaintDarkerThanItsInside() {
        val pixels = leftHalf()
        val plain = InkLayer(id = "ink", name = "Ink")
        val edged = withEffects(plain, LayerSwitches::toggleWatercolorEdge)
        assertEquals(10f, (edged.borderEffect as LayerBorderEffect.Watercolor).rangePx)
        val shown = composite(edged, pixels)

        val inside = shown[30 * size + 5]
        val rim = shown[30 * size + 31]
        assertEquals("the rim keeps its full strength", 255, alpha(rim))
        assertTrue("the inside thins a little", alpha(inside) in 150..254)
        assertTrue("the rim is darker than the inside", straightRed(rim) < straightRed(inside) - 60)
        assertEquals("outside the paint nothing appears", 0, shown[30 * size + 40])
        assertEquals("the layer's own pixels never change", red, pixels.pixelAt(31, 30))

        // Translucent black, which cannot get any darker, still pools at the rim.
        val wash = PixelTileSurface(size, size).also { surface ->
            surface.beginWrite("wash").run {
                for (y in 0 until size) for (x in 0 until size / 2) setPixel(x, y, 0x99000000.toInt())
                commit().close()
            }
        }
        val washed = composite(edged, wash)
        assertTrue("translucent paint is denser at its rim", alpha(washed[30 * size + 31]) > alpha(washed[30 * size + 5]))

        // A wider edge reaches further in; a weaker one darkens less.
        val narrow = composite(withEffects(plain) { LayerSwitches.watercolorEdge(it, 10f, .5f) }, pixels)
        val wide = composite(withEffects(plain) { LayerSwitches.watercolorEdge(it, 30f, .5f) }, pixels)
        assertTrue(alpha(wide[30 * size + 15]) > alpha(narrow[30 * size + 15]))
        val weak = composite(withEffects(plain) { LayerSwitches.watercolorEdge(it, 10f, .1f) }, pixels)
        assertTrue(straightRed(weak[30 * size + 31]) > straightRed(rim))
        // Turning it on replaces an outline edge, which shares the border.
        val outlined = withEffects(plain) { it.copy(border = LayerBorderEffect.Edge.STANDARD) }
        assertTrue(LayerSwitches.toggleWatercolorEdge(outlined.propertyEffects).border is LayerBorderEffect.Watercolor)
    }

    /** A base layer and a layer clipped to it, composited as the editor does, effects included. */
    private fun clippedOver(base: InkLayer, basePixels: PixelTileSurface): IntArray {
        val shading = InkLayer(id = "shading", name = "Shading", clippedToBelow = true)
        val blue = PixelTileSurface(size, size).also { surface ->
            surface.beginWrite("blue").run { for (y in 0 until size) for (x in 0 until size) setPixel(x, y, 0xff0000ff.toInt()); commit().close() }
        }
        val pixels = mapOf(base.id to basePixels, shading.id to blue)
        val nodes = LayerCompositingTree.project<PixelProjectionNode>(listOf(base, shading),
            paint = { layer -> pixels[layer.id]?.let { PixelProjectionNode.Paint(PixelLayerProjectionInput(layer.id, it.snapshot(),
                clipToBaseBelow = layer.clippedToBelow, effects = PixelLayerEffects.of(layer.propertyEffects, 300f, 1f))) } },
            group = { layer, children -> PixelProjectionNode.Group(layer.id, children, clipToBaseBelow = layer.clippedToBelow) })
        val result = PixelGroupProjectionCache(size, size).update(nodes).snapshot
        return IntArray(size * size) { result.pixelAt(it % size, it / size) }
    }

    @Test fun aLayerClippedToATexturedLayerFollowsTheTexturedShape() {
        val base = InkLayer(id = "base", name = "Base")
        // What the base shows with its texture: the clipped blue may cover exactly that much.
        val textured = withEffects(base, LayerSwitches::toggleTexture)
        val shownBase = composite(textured, leftHalf())
        val shown = clippedOver(textured, leftHalf())
        var thinned = 0
        for (y in 0 until size) for (x in 0 until size / 2) {
            val baseAlpha = alpha(shownBase[y * size + x])
            if (baseAlpha < 255) thinned++
            val blue = shown[y * size + x] and 255
            assertTrue("($x, $y): blue $blue follows the base's $baseAlpha", kotlin.math.abs(blue - baseAlpha) <= 2)
        }
        assertTrue("the texture thinned part of the base", thinned > 0)
        assertTrue("nothing outside the base", (0 until size).all { y -> (size / 2 until size).all { x -> shown[y * size + x] == 0 } })

        // Without the texture the clipped layer covers the whole base.
        val plain = clippedOver(base, leftHalf())
        assertTrue((0 until size).all { y -> (0 until size / 2).all { x -> plain[y * size + x] and 255 == 255 } })

        // The same holds for the watercolor edge, which thins the inside of the base.
        val edged = withEffects(base, LayerSwitches::toggleWatercolorEdge)
        val edgedBase = composite(edged, leftHalf())
        val overEdge = clippedOver(edged, leftHalf())
        assertTrue(kotlin.math.abs((overEdge[30 * size + 5] and 255) - alpha(edgedBase[30 * size + 5])) <= 2)
        assertTrue(alpha(edgedBase[30 * size + 5]) < 250)
    }

    @Test fun effectsAreUndoableAndSurviveSavingAndReopening() {
        val layer = InkLayer(id = "ink", name = "Ink")
        val page = InkPage(layers = listOf(layer))
        val on = LayerSwitches.watercolorEdge(LayerSwitches.texture(layer.propertyEffects, .7f, 150f), 9f, .4f)
        val edit = LayerPropertyEffectsEdit(layer.id, layer.propertyEffects, on)
        val applied = requireNotNull(edit.apply(page, undo = false))
        val shown = applied.layers.single()
        assertEquals(LayerPaperTexture(.7f, 150f), shown.paperTexture)
        assertEquals(LayerBorderEffect.Watercolor(rangePx = 9f, opacity = .8f, darkness = .4f, blurPx = 0f), shown.borderEffect)

        val undone = requireNotNull(edit.apply(applied, undo = true))
        assertEquals(layer, undone.layers.single())

        val document = InkDocument(title = "Effects", pages = listOf(applied))
        val reopened = DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(document)).pages.single().layers.single()
        assertEquals(shown.paperTexture, reopened.paperTexture)
        assertEquals(shown.borderEffect, reopened.borderEffect)
        // An older file without the texture opens with it off.
        val old = DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(InkDocument(title = "Old", pages = listOf(page))))
        assertNull(old.pages.single().layers.single().paperTexture)
    }
}
