package app.inkloom

import android.app.Application
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.ColorStudioPanel
import app.inkloom.ui.ColorStudioState
import app.inkloom.ui.LocalColorStudioState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The colour panel's transparent swatch and history scope. */
class ColorHistoryTransparentWindowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun transparentSwatchTogglesAndHistoryScopeSwitchesLists() {
        val state = ColorStudioState(ApplicationProvider.getApplicationContext<Application>())
        var transparent by mutableStateOf(false)
        var appWide by mutableStateOf(false)
        var picked: Int? = null
        val documentHistory = listOf(0xff112233.toInt())
        val appHistory = (0 until 40).map { 0xff000000.toInt() or (it * 0x010203) }
        compose.setContent {
            CompositionLocalProvider(LocalColorStudioState provides state) {
                androidx.compose.foundation.layout.Box(Modifier.width(360.dp).height(520.dp)) {
                    ColorStudioPanel(
                        color = 0xff112233.toInt(), language = UiLanguage.ENGLISH, onColorPreview = {}, onColorCommit = { picked = it },
                        onResizeWidth = null, fixedTab = 3,
                        colorHistory = if (appWide) appHistory else documentHistory,
                        transparentSelected = transparent, onTransparent = { transparent = !transparent },
                        appWideHistory = appWide, onAppWideHistory = { appWide = it },
                        availableHeight = 500.dp,
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Transparent color").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertTrue(transparent)
        compose.onNodeWithContentDescription("Transparent color").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        compose.onNodeWithContentDescription("Recent color 1").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
        compose.onNodeWithContentDescription("This document").performClick()
        compose.waitForIdle()
        assertTrue(appWide)
        compose.onNodeWithContentDescription("All documents").assertIsDisplayed()
        compose.onNodeWithContentDescription("Recent color 40").assertExists()
        compose.onNodeWithContentDescription("Recent color 1").performClick()
        compose.waitForIdle()
        assertEquals(appHistory.first(), picked)
    }
}
