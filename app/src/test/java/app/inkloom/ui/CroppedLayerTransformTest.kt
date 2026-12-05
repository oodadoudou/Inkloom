package app.inkloom.ui

import app.inkloom.document.PageCrop
import app.inkloom.document.PageElement
import app.inkloom.engine.v5.tools.SelectionAffineTransform
import org.junit.Assert.assertEquals
import org.junit.Test

/** Objects on a transformed layer of a cropped page move with its pixels. */
class CroppedLayerTransformTest {
    @Test fun anObjectMovesAsFarAsThePixelsOnACroppedPage() {
        // The visible page is the middle 60% of a 1000-unit page: 600 units, drawn on a 600-pixel raster.
        val crop = PageCrop(left = .2f, top = 0f, right = .8f, bottom = 1f)
        val text = PageElement.Text(x = .5f, y = .5f, width = 100f, height = 50f, text = "Hi")
        val moved = MixedSelectionDraft.moved(listOf(text), SelectionAffineTransform(centerX = 300f, centerY = 500f, translateX = 60f),
            600, 1000, 600f, 1000f, false, crop).single()
        // 60 visible units right is .06 of the whole page.
        assertEquals(.56f, moved.x, 1e-4f)
        assertEquals(.5f, moved.y, 1e-4f)
    }
}
