package app.inkloom.settings

import app.inkloom.document.ExportSizeMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** Export settings come back after a restart and through the settings backup, with their presets. */
class ExportPresetsTest {
    private val web = ExportSettings(format = "WEBP", quality = 80, sizeMode = ExportSizeMode.SCALE, scale = 50f, includeBackground = false)
    private val print = ExportSettings(format = "TIFF", sizeMode = ExportSizeMode.DPI, dpi = 600f)

    @Test fun presetsAndLastSettingsSurviveTheBackup() {
        val presets = ExportPresets(last = web).saved("Web", web).saved("Print", print)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(AppSettings(exportPresets = presets))).getOrThrow().settings
        assertEquals(presets, restored.exportPresets)
        assertEquals(presets, ExportPresets.decode(ExportPresets.encode(presets)))
    }

    @Test fun savingANameAgainReplacesItAndBlankNamesAreIgnored() {
        val presets = ExportPresets().saved("Web", web).saved("Web", web.copy(quality = 60)).saved("  ", print)
        assertEquals(listOf("Web"), presets.presets.map { it.name })
        assertEquals(60, presets.presets.single().settings.quality)
        assertEquals(emptyList<NamedExportSettings>(), presets.removed("Web").presets)
        assertEquals(ExportPresets(), ExportPresets.decode("{broken"))
    }
}
