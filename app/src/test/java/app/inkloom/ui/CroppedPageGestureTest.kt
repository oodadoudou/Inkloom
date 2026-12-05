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
}
