package app.inkloom.color

import org.junit.Assert.assertEquals
import org.junit.Test

class SaveProfileDefaultTest {
    private val preferencesRgb = "assets/AdobeRGB.icc"

    @Test fun aCanvasWithItsOwnProfileExportsWithItUnderEitherChoice() {
        val own = PageColorManagement(outputProfile = "assets/own.icc")
        assertEquals(own, OutputProfiles.forSaving(own, preferencesRgb, usePreferences = true))
        assertEquals(own, OutputProfiles.forSaving(own, preferencesRgb, usePreferences = false))
        val p3 = PageColorManagement(outputSpace = RgbOutputSpace.DISPLAY_P3)
        assertEquals(p3, OutputProfiles.forSaving(p3, preferencesRgb, usePreferences = true))
    }

    @Test fun byDefaultACanvasWithNoProfileEmbedsPreferencesRgbProfile() {
        val plain = PageColorManagement()
        assertEquals(preferencesRgb, OutputProfiles.forSaving(plain, preferencesRgb, usePreferences = true).outputProfile)
        assertEquals("Document's profile keeps it plain sRGB", null, OutputProfiles.forSaving(plain, preferencesRgb, usePreferences = false).outputProfile)
    }
}
