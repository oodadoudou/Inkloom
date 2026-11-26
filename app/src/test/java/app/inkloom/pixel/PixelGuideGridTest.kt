package app.inkloom.pixel

import app.inkloom.settings.AppSettings
import app.inkloom.settings.AppSettingsBackupCodec
import org.junit.Assert.assertEquals
import org.junit.Test

class PixelGuideGridTest {
    @Test fun tappingCyclesThroughEveryGridAndBackToNone() {
        val seen = generateSequence(PixelGuideGrid.NONE) { it.next }.take(PixelGuideGrid.entries.size + 1).toList()
        assertEquals(PixelGuideGrid.entries + PixelGuideGrid.NONE, seen)
        assertEquals(PixelGuideGrid.NONE, PixelGuideGrid.decode("SOMETHING_ELSE"))
    }

    @Test fun gridAndWrapSurviveABackup() {
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(
            AppSettings(pixelGuideGrid = PixelGuideGrid.ISO_32, pixelWrap = true, pixelGrid = false))).getOrThrow().settings
        assertEquals(PixelGuideGrid.ISO_32, restored.pixelGuideGrid)
        assertEquals(true, restored.pixelWrap); assertEquals(false, restored.pixelGrid)
    }
}
