package app.inkloom.settings

import app.inkloom.engine.v5.history.EngineTransactionJournal
import org.junit.Assert.assertEquals
import org.junit.Test

class UndoStepsSettingTest {
    private fun roundTrip(settings: AppSettings) = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings

    @Test fun `number of undo survives a backup and old backups keep one hundred`() {
        assertEquals(40, roundTrip(AppSettings(undoSteps = 40)).undoSteps)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        assertEquals(EngineTransactionJournal.DEFAULT_CAPACITY, AppSettingsBackupCodec.decode(old).getOrThrow().settings.undoSteps)
    }

    @Test fun `restored values stay inside the allowed range`() {
        assertEquals(EngineTransactionJournal.MAXIMUM_CAPACITY, roundTrip(AppSettings(undoSteps = 5_000)).undoSteps)
        assertEquals(EngineTransactionJournal.MINIMUM_CAPACITY, roundTrip(AppSettings(undoSteps = 1)).undoSteps)
    }
}
