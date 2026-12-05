package app.inkloom.ui

import app.inkloom.document.LightTableLayer
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.LightTableToolOptions
import app.inkloom.settings.ViewToolExtras
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewAndLightTableToolTest {
    @After fun reset() { ActiveCanvasPreferences.value = CanvasPreferences() }

    @Test fun aLightTableLayerTurnsAndFlipsAboutTheCentreSetByATap() {
        val layer = LightTableLayer(x = .2f, y = 0f, pivotX = 0f, pivotY = 0f)
        val turned = layer.turned(90f, 100f, 100f)
        assertEquals(0f, turned.x, 1e-4f); assertEquals(.2f, turned.y, 1e-4f); assertEquals(90f, turned.rotation, 1e-4f)
        assertEquals(-.2f, layer.flipped(horizontal = true).x, 1e-6f)
        assertEquals(.2f, LightTableLayer(x = .2f).turned(90f, 100f, 100f).x, 0f)
    }

    @Test fun twoFingersOnlyDoWhatTouchAllows() {
        val begun = floatArrayOf(0f, 0f, 10f, 0f)
        val now = floatArrayOf(20f, 0f, 40f, 0f)
        val moved = LightTableTool.twoFinger(LightTableLayer(), begun, now, 100, 100, LightTableToolOptions(twoFingerMove = true))
        assertEquals(.25f, moved.x, 1e-4f); assertEquals(1f, moved.scale, 0f)
        val scaled = LightTableTool.twoFinger(LightTableLayer(), begun, now, 100, 100, LightTableToolOptions(twoFingerScale = true))
        assertEquals(0f, scaled.x, 0f); assertEquals(2f, scaled.scale, 1e-4f)
    }

    @Test fun zoomOnADraggedAreaFitsTheBoxAndZoomOutStepsOut() {
        ActiveCanvasPreferences.value = CanvasPreferences(viewTools = ViewToolExtras(zoomDragArea = true))
        val gestures = ViewToolGestures()
        gestures.areaMove(10f, 10f, 60f, 35f)
        val (dx, dy, factor) = gestures.areaFinish(200, 100, 4f)!!
        assertEquals(65f, dx, 1e-4f); assertEquals(27.5f, dy, 1e-4f); assertEquals(4f, factor, 1e-4f)
        assertNull(gestures.areaFinish(200, 100, 4f))
        assertEquals(.5f, ViewZoomDrag.tap(ModifierAction.NONE, zoomOut = true), 0f)
        assertEquals(2f, ViewZoomDrag.tap(ModifierAction.ZOOM_OUT, zoomOut = true), 0f)
    }
}
