package app.inkloom.ui

import app.inkloom.document.BalloonShape
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.PageCrop
import app.inkloom.document.PageElement
import app.inkloom.document.defaultInkLayers
import app.inkloom.settings.TextToolSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Text tool's new text and balloons land on the editing layer, at the tap, in the tool's settings. */
class TextInsertLayerTest {
    private val page = InkPage(width = 1000f, height = 1000f, layers = defaultInkLayers() + InkLayer(id = "two", name = "Layer 2"))

    @Test fun newTextGoesOnTheEditingLayer() {
        val text = insertedText(TextToolSettings(), page, null, "Hi", TextPlacement(.5f, .5f), 0xFF000000, layerId = "two") as PageElement.Text
        assertEquals("two", text.layerId)
    }

    @Test fun aBalloonFromTheInsertDialogSitsAtTheTapOnTheEditingLayerInTheTextToolsFont() {
        val cropped = page.copy(crop = PageCrop(left = .5f, top = 0f, right = 1f, bottom = 1f))
        val made = insertedBalloon(TextToolSettings(font = "serif", vertical = true), cropped, BalloonShape.ELLIPSE, "Hi",
            TextPlacement(.5f, .4f), 0xFF000000, 0xFFFFFFFF, null, "two")
        val balloon = made.filterIsInstance<PageElement.Balloon>().single()
        val text = made.filterIsInstance<PageElement.Text>().single()
        // The tap at the middle of the visible right half is three quarters across the whole page.
        assertEquals(.75f, balloon.x, 1e-4f)
        assertEquals(.4f, balloon.y, 1e-4f)
        assertEquals(listOf("two", "two"), made.map { it.layerId })
        assertEquals(text.id, balloon.textId)
        assertEquals("serif", text.fontFamily)
        assertEquals(true, text.vertical)
    }
}
