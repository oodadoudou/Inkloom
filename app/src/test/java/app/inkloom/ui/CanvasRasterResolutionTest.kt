package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasRasterResolutionTest {
    @Test fun defaultPaperKeepsItsAuthored1600PixelWidth() {
        assertEquals(1600, CanvasRasterResolution.forPage(InkPage()))
    }

    @Test fun smallImportedPageGetsBaselineDrawingDensity() {
        assertEquals(1600, CanvasRasterResolution.forDimensions(612f, 792f))
    }

    @Test fun authoredPageAboveBaselineIsNotDownsampledWhenInsideBudget() {
        assertEquals(2400, CanvasRasterResolution.forDimensions(2400f, 1800f))
    }

    @Test fun largeAndTallPagesStayInsideCompositorDimensionAndPixelBudgets() {
        listOf(20_000f to 20_000f, 10_000f to 20_000f, 20_000f to 10_000f).forEach { (width, height) ->
            val chosenWidth = CanvasRasterResolution.forDimensions(width, height)
            val chosenHeight = (chosenWidth * height / width).toInt().coerceAtLeast(1)
            assertTrue(chosenWidth <= CanvasRasterResolution.MAXIMUM_DIMENSION)
            assertTrue(chosenHeight <= CanvasRasterResolution.MAXIMUM_DIMENSION)
            assertTrue(chosenWidth.toLong() * chosenHeight <= CanvasRasterResolution.MAXIMUM_PIXELS)
        }
    }

    @Test fun cropUsesVisiblePaperAspectAndResolution() {
        val cropped = InkPage(width = 3200f, height = 2400f, crop = PageCrop(.25f, 0f, .75f, 1f))
        assertEquals(1600, CanvasRasterResolution.forPage(cropped))
    }

    @Test fun pixelArtPagesKeepOneRasterPixelPerPagePixel() {
        assertEquals(64, CanvasRasterResolution.forPage(InkPage(width = 64f, height = 48f, pixelArt = true)))
        assertEquals(1024, CanvasRasterResolution.forDimensions(1024f, 1024f, pixelArt = true))
        // The same small page as a drawing is raised to the drawing baseline.
        assertEquals(CanvasRasterResolution.BASELINE_DRAWING_WIDTH, CanvasRasterResolution.forPage(InkPage(width = 64f, height = 48f)))
    }

    @Test fun thePixelGridWaitsUntilPixelsAreLargeOnScreen() {
        org.junit.Assert.assertFalse(PixelGridRule.visible(3f))
        org.junit.Assert.assertTrue(PixelGridRule.visible(PixelGridRule.MINIMUM_CELL_PX))
        org.junit.Assert.assertFalse(PixelGridRule.visible(Float.NaN))
    }
}
