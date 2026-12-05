package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerRulers
import app.inkloom.document.PageCrop
import app.inkloom.document.RulerShape
import app.inkloom.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class ObjectRulerCropTest {
    @Test fun aRulerTappedOnACroppedPageIsPicked() {
        // A vertical ruler at x = .75 of the whole page shows in the middle of the right-half crop.
        val ruler = RulerShape.Straight(x1 = .75f, y1 = .1f, x2 = .75f, y2 = .9f)
        val page = InkPage(width = 1000f, height = 1000f, crop = PageCrop(left = .5f),
            layers = listOf(InkLayer(id = "r", name = "Ruled", rulers = LayerRulers(shapes = listOf(ruler)))))
        ObjectLayerRules.update(page, AppSettings())
        assertEquals("r" to 0, ObjectLayerRules.rulerAt(.5f, .5f, 4f))
        assertEquals(null, ObjectLayerRules.rulerAt(.75f, .5f, 4f))
    }
}
