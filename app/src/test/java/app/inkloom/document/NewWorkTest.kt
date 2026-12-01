package app.inkloom.document

import app.inkloom.settings.CanvasPreset
import app.inkloom.settings.CanvasPresetCodec
import app.inkloom.ui.pictureSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** File > New and Canvas properties as CSP: what the new or changed work holds. */
class NewWorkTest {
    private fun picture() = DocumentKinds.picture("Work", DocumentKind.CANVAS, 1000, 800, PaperColorCatalog.WHITE)

    @Test fun monochromeWorkDrawsItsFirstLayerInMonochromeAndKeepsThePaper() {
        val made = WorkSettings.applied(picture(), NewWorkOptions(expression = LayerExpressionMode.MONOCHROME, frequency = 85f))
        val layers = made.pages.first().layers
        assertEquals(LayerExpressionMode.MONOCHROME, layers.first { it.role == LayerRole.INK }.expressionColor?.mode)
        assertNull(layers.first { it.role == LayerRole.BACKGROUND }.expressionColor)
        assertEquals(LayerExpressionMode.MONOCHROME, made.expression)
        assertEquals(85f, made.toneFrequency)
    }

    @Test fun animatedIllustrationShowsADifferentCelOnEachFrame() {
        val made = WorkSettings.applied(picture(), NewWorkOptions(animation = AnimatedIllustration(cels = 4, frameRate = 12)))
        val page = made.pages.first()
        val folder = page.layers.single { it.animation != null }
        val track = requireNotNull(folder.animation)
        val shown = (0 until 4).map { AnimationFrames.celAt(track, it) }
        assertEquals(4, shown.toSet().size)
        assertTrue(shown.all { id -> page.layers.any { it.id == id && it.parentId == folder.id } })
        assertEquals(12, track.frameRate)
        assertEquals(PageTimeline(12, 4), page.timeline)
        assertEquals(0, AnimationFrames.current(page))
    }

    @Test fun templateAddsItsLayersWithoutTakingOverThePagesLayers() {
        val page = picture().pages.first()
        val template = InkPage(width = 500f, height = 500f, layers = defaultInkLayers() + listOf(
            InkLayer(id = "pixels", name = "Pixels", rasterTileSurface = RasterTileSurfaceRef("m", "s", 500, 500, 128, 1)),
            InkLayer(id = "frame", name = "Frame")),
            elements = listOf(PageElement.Shape(x = .1f, y = .1f, width = 10f, height = 10f, layerId = "frame", kind = ShapeKind.RECTANGLE)))
        val result = WorkSettings.withTemplate(page, template)
        val added = result.layers.drop(page.layers.size)
        // The template's first layer and the frame come in; its pixels are a different size, so they stay out.
        assertEquals(listOf("Layer 1", "Frame"), added.map { it.name })
        assertEquals(result.layers.size, result.layers.map { it.id }.toSet().size)
        assertEquals(page.layers, result.layers.take(page.layers.size))
        assertEquals(added.last().id, result.elements.single().layerId)
    }

    @Test fun newWorkFromATemplateKeepsTheChosenSize() {
        val template = InkPage(width = 300f, height = 300f, layers = defaultInkLayers() + InkLayer(id = "frame", name = "Frame"))
        val page = WorkSettings.applied(picture(), NewWorkOptions(template = template)).pages.single()
        assertEquals(1000f to 800f, page.width to page.height)
        assertTrue(page.layers.any { it.name == "Frame" })
    }

    @Test fun sizesTypedInPrintUnitsBecomePixelsAtTheResolution() {
        assertEquals(2894 to 4093, pictureSize(DocumentKind.CANVAS, "custom", "210", "297", CanvasUnit.MILLIMETERS, 350))
        assertEquals(300 to 600, pictureSize(DocumentKind.CANVAS, "custom", "72", "144", CanvasUnit.POINTS, 300))
        assertEquals(1050 to 1050, pictureSize(DocumentKind.CANVAS, "custom", "3", "3", CanvasUnit.INCHES, 350))
    }

    @Test fun savedPresetsComeBackAndANameWithATabCannotBreakThem() {
        val presets = CanvasPresetCodec.added(listOf(CanvasPreset("B5", 182f, 257f, CanvasUnit.MILLIMETERS, 600)),
            CanvasPreset("Card\tback", 3.5f, 2f, CanvasUnit.INCHES, 350))
        val restored = CanvasPresetCodec.decode(CanvasPresetCodec.encode(presets))
        assertEquals(listOf("B5", "Card back"), restored.map { it.name })
        assertEquals(CanvasPreset("Card back", 3.5f, 2f, CanvasUnit.INCHES, 350), restored.last())
    }
}
