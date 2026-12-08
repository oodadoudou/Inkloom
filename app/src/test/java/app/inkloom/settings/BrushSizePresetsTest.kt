package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSizePresetsTest {
    @Test fun addingSortsAndIgnoresASizeAlreadyThere() {
        assertEquals(listOf(3f, 6f, 9f, 12f, 24f, 48f), BrushSizePresets.add(BrushSizePresets.DEFAULT, 9.04f, pixel = false))
        assertEquals(BrushSizePresets.DEFAULT, BrushSizePresets.add(BrushSizePresets.DEFAULT, 12.3f, pixel = false))
        assertFalse(BrushSizePresets.canAdd(BrushSizePresets.DEFAULT, 6.02f, pixel = false))
        assertTrue(BrushSizePresets.canAdd(BrushSizePresets.DEFAULT, 6.2f, pixel = false))
        assertEquals(listOf(2.5f, 3f, 6f), BrushSizePresets.normalize(listOf(6f, 2.54f, 3f, 6.01f, Float.NaN), pixel = false))
    }

    @Test fun thereAreAtMostEightAndAtLeastOne() {
        val full = (1..8).map { it * 5f }
        assertEquals(8, BrushSizePresets.normalize(full + 100f + 200f, pixel = false).size)
        assertFalse(BrushSizePresets.canAdd(full, 3f, pixel = false))
        assertEquals(full, BrushSizePresets.add(full, 3f, pixel = false))
        val one = listOf(12f)
        assertFalse(BrushSizePresets.canRemove(one))
        assertEquals(one, BrushSizePresets.remove(one, 12f, pixel = false))
        assertEquals(listOf(3f, 12f, 24f, 48f), BrushSizePresets.remove(BrushSizePresets.DEFAULT, 6f, pixel = false))
        assertEquals("an empty list falls back to the defaults", BrushSizePresets.DEFAULT, BrushSizePresets.normalize(emptyList(), pixel = false))
    }

    @Test fun settingAPresetToTheCurrentSizeKeepsTheListSortedAndDistinct() {
        assertEquals(listOf(3f, 6f, 24f, 48f, 60f), BrushSizePresets.replace(BrushSizePresets.DEFAULT, 12f, 60f, pixel = false))
        assertEquals("a size already there merges", listOf(3f, 6f, 24f, 48f), BrushSizePresets.replace(BrushSizePresets.DEFAULT, 12f, 24f, pixel = false))
        assertEquals(listOf(900f), BrushSizePresets.replace(listOf(5f), 5f, 900f, pixel = false))
        assertEquals(listOf(5000f), BrushSizePresets.replace(listOf(5f), 5f, 9000f, pixel = false))
    }

    @Test fun pixelPagesKeepWholeNumbers() {
        assertEquals(listOf(1f, 2f, 3f, 4f, 8f, 16f), BrushSizePresets.add(BrushSizePresets.PIXEL_DEFAULT, 2.6f, pixel = true))
        assertFalse(BrushSizePresets.canAdd(BrushSizePresets.PIXEL_DEFAULT, 2.4f, pixel = true))
        assertEquals(listOf(1f, 32f), BrushSizePresets.normalize(listOf(.2f, 1.4f, 90f), pixel = true))
        assertTrue(BrushSizePresets.add(BrushSizePresets.PIXEL_DEFAULT, 5.5f, pixel = true).all { it % 1f == 0f })
    }

    @Test fun theListEncodesAndOldOrDamagedSettingsReadAsTheDefaults() {
        val custom = listOf(2.5f, 7f, 40f)
        assertEquals(custom, BrushSizePresets.decode(BrushSizePresets.encode(custom), pixel = false))
        assertEquals(BrushSizePresets.DEFAULT, BrushSizePresets.decode(null, pixel = false))
        assertEquals(BrushSizePresets.PIXEL_DEFAULT, BrushSizePresets.decode("", pixel = true))
        assertEquals(BrushSizePresets.DEFAULT, BrushSizePresets.decode("x,y", pixel = false))
        assertEquals(listOf(4f, 9f), BrushSizePresets.decode("9, junk ,4", pixel = false))
    }

    @Test fun presetsSurviveABackupAndOldBackupsUseTheDefaults() {
        val settings = AppSettings(contextBarSizePresets = listOf(2f, 9f, 30f), contextBarPixelSizePresets = listOf(1f, 3f, 5f))
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(listOf(2f, 9f, 30f), restored.contextBarSizePresets)
        assertEquals(listOf(1f, 3f, 5f), restored.contextBarPixelSizePresets)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        val defaults = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertEquals(BrushSizePresets.DEFAULT, defaults.contextBarSizePresets)
        assertEquals(BrushSizePresets.PIXEL_DEFAULT, defaults.contextBarPixelSizePresets)
    }
}
