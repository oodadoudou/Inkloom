package app.inkloom.ui

import app.inkloom.document.PageViewportStore
import app.inkloom.document.ViewportState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageFitBoxTest {
    @Test fun fitToScreenWithADockedPaletteKeepsTheWholePageVisible() {
        val aspect = 210f / 297f
        // The page box comes from the whole editor area; a palette then takes 600 px of its width.
        val base = PageFitBox.size(2000f, 1200f, aspect)
        val zoom = PageFitBox.fitZoom(base, 1400f, 1200f, aspect)
        assertTrue(base.width * zoom <= 1400f && base.height * zoom <= 1200f)
        // A palette narrower than the page's margin leaves the fitted page at its own box.
        val portrait = PageFitBox.fitZoom(base, 1000f, 1200f, aspect)
        assertEquals(1f, portrait, 1e-4f)
        val narrow = PageFitBox.fitZoom(base, 500f, 1200f, aspect)
        assertEquals(500f * .88f, base.width * narrow, .5f)
    }

    @Test fun aPageNotYetShownOpensAtTheFittedView() {
        val store = PageViewportStore()
        val fitted = ViewportState(.7f, 0f, 0f, 0f)
        assertEquals(.7f, store.restore("new", fitted).scale, 1e-4f)
        store.save("new", ViewportState(2f, 10f, 0f, 0f))
        assertEquals(2f, store.restore("new", fitted).scale, 1e-4f)
    }
}
