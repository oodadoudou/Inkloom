package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class GradientToolSettingsBackupTest {
    @Test fun createGradientLayerStartFromCenterAndContourPaintSurviveABackup() {
        val settings = AppSettings(gradientCreatesLayer = true, gradientStartFromCenter = true, gradientContourPaint = true)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(true, restored.gradientCreatesLayer)
        assertEquals(true, restored.gradientStartFromCenter)
        assertEquals(true, restored.gradientContourPaint)
    }
}
