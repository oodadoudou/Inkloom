package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.PageElement
import app.inkloom.settings.TextAntiAlias
import app.inkloom.settings.TextToolMore
import app.inkloom.settings.TextToolSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/** Text Anti-aliasing Canvas follows the canvas's expression colour: hard edges on a monochrome canvas. */
class TextCanvasAntiAliasTest {
    private val settings = TextToolSettings(more = TextToolMore(antiAlias = TextAntiAlias.CANVAS))

    private fun smooth(settings: TextToolSettings, expression: LayerExpressionMode?) =
        (insertedText(settings, InkPage(), null, "A", null, 0xFF000000, expression = expression) as PageElement.Text).look.antiAlias

    @Test fun canvasAntiAliasingIsOffOnAMonochromeCanvasOnly() {
        assertEquals(true, smooth(settings, null))
        assertEquals(true, smooth(settings, LayerExpressionMode.GRAY))
        assertEquals(false, smooth(settings, LayerExpressionMode.MONOCHROME))
        assertEquals(true, smooth(settings.copy(more = TextToolMore(antiAlias = TextAntiAlias.ON)), LayerExpressionMode.MONOCHROME))
    }
}
