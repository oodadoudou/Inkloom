package app.inkloom.settings

import app.inkloom.document.SpecialRulerMode
import app.inkloom.model.SymmetryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymmetryAndCurveRulerSettingsTest {
    @Test fun symmetryRulerAndCurveRulerSurviveABackup() {
        val curve = listOf(.2f, .5f, .5f, .3f, .8f, .5f)
        val settings = AppSettings(symmetryMode = SymmetryMode.LINES, symmetryLines = 12, symmetryRotationOnly = true,
            specialRulerMode = SpecialRulerMode.RADIAL_CURVE, specialRulerCurve = curve)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(SymmetryMode.LINES, restored.symmetryMode)
        assertEquals(12, restored.symmetryLines)
        assertTrue(restored.symmetryRotationOnly)
        assertEquals(SpecialRulerMode.RADIAL_CURVE, restored.specialRulerMode)
        assertEquals(curve, restored.specialRulerCurve)
    }

    @Test fun olderBackupsUseTheDefaults() {
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{"symmetryMode":"RADIAL_6","symmetryLines":99,"specialRulerCurve":[1,2]}}""".encodeToByteArray()
        val restored = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertEquals(SymmetryMode.RADIAL_6, restored.symmetryMode)
        assertEquals(32, restored.symmetryLines)
        assertFalse(restored.symmetryRotationOnly)
        assertEquals(emptyList<Float>(), restored.specialRulerCurve)
    }
}
