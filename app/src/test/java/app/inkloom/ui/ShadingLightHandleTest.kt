package app.inkloom.ui

import app.inkloom.engine.v5.tools.ShadingSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class ShadingLightHandleTest {
    @Test fun `dragging the directional light's handle to where it is drawn keeps the light where it was`() {
        val light = ShadingSettings(ballLight = false, angleDegrees = 225f, elevation = .45f)
        for (aspect in listOf(.7f, 1f, 1.6f)) {
            val at = ShadingLightHandle.position(light, aspect)
            val moved = ShadingLightHandle.moved(light, at.x, at.y, aspect)
            assertEquals(225f, moved.angleDegrees, .5f)
            assertEquals(.45f, moved.elevation, .01f)
        }
    }

    @Test fun `a handle dragged to the right puts the light on the right`() {
        val moved = ShadingLightHandle.moved(ShadingSettings(ballLight = false), .8f, .5f, 1f)
        assertEquals(0f, moved.angleDegrees, .5f)
    }
}
