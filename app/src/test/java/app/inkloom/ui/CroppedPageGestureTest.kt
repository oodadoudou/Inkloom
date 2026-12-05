package app.inkloom.ui

import app.inkloom.document.FrameCrop
import app.inkloom.document.FrameGeometry
import app.inkloom.document.PageCrop
import org.junit.Assert.assertEquals
import org.junit.Test

class CroppedPageGestureTest {
    private val rightHalf = PageCrop(left = .5f, right = 1f)

    @Test fun focusLinesDrawnInTheMiddleOfARightHalfCropCentreOnThatHalf() {
        val placed = EffectLineGesture.Ellipse(.5f, .5f, .2f, .2f).uncropped(rightHalf) as EffectLineGesture.Ellipse
        assertEquals(.75f, placed.centerX, 1e-6f)
        assertEquals(.5f, placed.centerY, 1e-6f)
        assertEquals(.1f, placed.halfWidth, 1e-6f)
        assertEquals(.2f, placed.halfHeight, 1e-6f)
    }

    @Test fun aFrameDrawnOnACroppedPageLandsWhereItWasDrawnAndBack() {
        val drawn = FrameGeometry.rectangle(0f, .1f, .5f, .4f)
        val kept = FrameCrop.unproject(listOf(drawn), rightHalf).single()
        assertEquals(listOf(.5f, .1f, .75f, .1f, .75f, .4f, .5f, .4f), kept.points)
        assertEquals(drawn.points, FrameCrop.project(listOf(kept), rightHalf).single().points)
    }

    private val page = app.inkloom.document.InkPage(width = 1000f, height = 1000f, crop = rightHalf,
        layers = listOf(app.inkloom.document.InkLayer(id = "b", name = "Balloons"), app.inkloom.document.InkLayer(id = "locked", name = "Locked", locked = true)))

    @Test fun aBalloonDrawnOnACroppedPageIsTheSizeAndPlaceDrawn() {
        // Dragged from (100, 100) to (300, 200) on the visible 500 × 1000 page: x 600..800 on the whole page.
        val made = BalloonToolPlacement.elements(page, app.inkloom.document.BalloonGesture.Ellipse(100f, 100f, 300f, 200f),
            app.inkloom.settings.BalloonToolSettings(), 0, 0, "b").single() as app.inkloom.document.PageElement.Balloon
        assertEquals(.6f, made.x, 1e-4f); assertEquals(.1f, made.y, 1e-4f)
        assertEquals(200f, made.width, 1e-3f); assertEquals(100f, made.height, 1e-3f)
    }

    @Test fun aTailDrawnOnACroppedPageFindsItsBalloonAndLeavesItWhereItIs() {
        val balloon = app.inkloom.document.PageElement.Balloon(x = .6f, y = .1f, width = 200f, height = 100f, layerId = "b")
        val withBalloon = page.copy(elements = listOf(balloon))
        val shown = app.inkloom.document.PageCropTransform.project(withBalloon)
        // Its middle shows at (200, 150) on the visible page.
        assertEquals(balloon.id, BalloonToolPlacement.tailBalloonAt(shown, 200f, 150f)?.id)
        val tail = app.inkloom.document.BalloonGesture.Tail(balloon.id, listOf(app.inkloom.document.ShapeVertex(200f, 150f), app.inkloom.document.ShapeVertex(200f, 400f)))
        val tailed = BalloonToolPlacement.elements(withBalloon, tail, app.inkloom.settings.BalloonToolSettings(), 0, 0, "b").single() as app.inkloom.document.PageElement.Balloon
        assertEquals(.6f, tailed.x, 1e-4f); assertEquals(.1f, tailed.y, 1e-4f)
        assertEquals(1, tailed.tails.size)
    }

    @Test fun tailsSkipFlashBalloonsAndLockedLayers() {
        val locked = app.inkloom.document.PageElement.Balloon(x = .6f, y = .1f, width = 200f, height = 100f, layerId = "locked")
        val flash = app.inkloom.document.FlashBalloon.of(app.inkloom.document.LayerGenerator.EffectLines(kind = app.inkloom.document.EffectLineKind.FLASH,
            centerX = .7f, centerY = .5f, innerWidth = .1f, innerHeight = .1f), 1000f, 1000f, "b")
        val shown = app.inkloom.document.PageCropTransform.project(page.copy(elements = listOf(locked, flash)))
        assertEquals(null, BalloonToolPlacement.tailBalloonAt(shown, 200f, 150f))
        assertEquals(null, BalloonToolPlacement.tailBalloonAt(shown, 200f, 500f))
    }
}
