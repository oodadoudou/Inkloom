package app.inkloom

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.inkloom.document.ComicBinding
import app.inkloom.document.ComicPresets
import app.inkloom.document.ComicSetup
import app.inkloom.document.InkPage
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.ComicPageSetupDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ComicPageSetupDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun aPresetAndRightBindingApply() {
        var applied: ComicSetup? = null
        compose.setContent {
            ComicPageSetupDialog(null, InkPage(width = 2480f, height = 3508f, dpi = 300f), UiLanguage.ENGLISH, {}) { applied = it }
        }
        compose.onNodeWithText("A5").performClick()
        compose.onAllNodesWithText("Right")[0].performClick()
        compose.onNodeWithText("Apply").performClick()
        compose.waitForIdle()
        val setup = requireNotNull(applied)
        assertEquals(148f, setup.trimWidth)
        assertEquals(ComicBinding.RIGHT, setup.binding)
        assertEquals(true, setup.firstPageLeft)
    }

    @Test fun removeClearsAnExistingSetup() {
        var applied: ComicSetup? = ComicPresets.all.first().setup
        compose.setContent {
            ComicPageSetupDialog(applied, InkPage(width = 2591f, height = 3624f, dpi = 350f), UiLanguage.ENGLISH, {}) { applied = it }
        }
        compose.onNodeWithText("Remove").performClick()
        compose.waitForIdle()
        assertNull(applied)
    }

    @Test fun marginsLeavingNoSafeAreaBlockApply() {
        val tight = ComicPresets.all.first().setup.let { it.copy(safe = it.safe.copy(inner = 100f, outer = 90f)) }
        compose.setContent {
            ComicPageSetupDialog(tight, InkPage(width = 2591f, height = 3624f, dpi = 350f), UiLanguage.ENGLISH, {}) {}
        }
        compose.onNodeWithText("Margins must leave a safe area").assertExists()
        compose.onNodeWithText("Apply").assertIsNotEnabled()
    }
}
