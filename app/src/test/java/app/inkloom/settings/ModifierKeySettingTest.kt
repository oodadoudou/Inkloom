package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModifierKeySettingTest {
    private fun roundTrip(settings: AppSettings) = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings

    @Test fun `the modifier key survives a backup`() {
        val restored = roundTrip(AppSettings(modifierKey = true, modifierKeyAssignment = ModifierKeyAssignment.CTRL_ALT, modifierKeyX = .3f, modifierKeyY = .8f))
        assertTrue(restored.modifierKey)
        assertEquals(ModifierKeyAssignment.CTRL_ALT, restored.modifierKeyAssignment)
        assertEquals(.3f, restored.modifierKeyX, 0f)
        assertEquals(.8f, restored.modifierKeyY, 0f)
    }

    @Test fun `old backups keep it off and bad values fall back`() {
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{"modifierKeyAssignment":"META","modifierKeyX":7}}""".encodeToByteArray()
        val restored = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertFalse(restored.modifierKey)
        assertEquals(ModifierKeyAssignment.SHIFT, restored.modifierKeyAssignment)
        assertEquals(1f, restored.modifierKeyX, 0f)
        assertEquals(ModifierKeyPlacement.DEFAULT_Y, restored.modifierKeyY, 0f)
        assertEquals(ModifierKeyPlacement.DEFAULT_X, ModifierKeyPlacement.clamp(Float.NaN, ModifierKeyPlacement.DEFAULT_X), 0f)
    }
}
