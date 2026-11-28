package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasPreferencesTest {
    @Test fun zoomStepsThroughTheScaleListAndStopsAtItsEnds() {
        val preferences = CanvasPreferences(scaleList = listOf(50f, 100f, 200f))
        assertEquals(200f, preferences.nextScale(100f, zoomIn = true), 0f)
        assertEquals(100f, preferences.nextScale(73f, zoomIn = true), 0f)
        assertEquals(50f, preferences.nextScale(73f, zoomIn = false), 0f)
        assertEquals(200f, preferences.nextScale(200f, zoomIn = true), 0f)
        assertEquals(50f, preferences.nextScale(10f, zoomIn = false), 0f)
    }

    @Test fun preferencesSurviveABackupAndBadValuesFallBack() {
        val preferences = CanvasPreferences(scaleList = listOf(25f, 100f, 400f), angleStep = 15f,
            cursors = mapOf(CursorToolType.FILL to CursorShape.SIGHT), smallCursor = SmallCursorDisplay.LINE,
            handleSizeDp = 10f, undoIntervalSeconds = 1.5f, moveLayerKeepOriginal = true)
        val settings = AppSettings(canvasPreferences = preferences.encode())
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(preferences, CanvasPreferences.decode(restored.canvasPreferences))
        assertEquals(CanvasPreferences(), CanvasPreferences.decode("{not json"))
        assertEquals(CanvasPreferences.DEFAULT_SCALES, CanvasPreferences.decode("""{"scaleList":[-1,0]}""").scaleList)
    }
}
