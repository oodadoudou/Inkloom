package app.inkloom

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.inkloom.document.InkDocument
import app.inkloom.document.PageTemplateCatalog
import app.inkloom.document.PageTemplateOperations
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.WebtoonExportDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Webtoon export asks for the strip width and the slice height; sizes out of range cannot export. */
class WebtoonExportDialogTest {
    @get:Rule val compose = createComposeRule()

    private val webtoon = InkDocument(title = "Episode", webtoon = true,
        pages = List(2) { PageTemplateOperations.newPage(PageTemplateCatalog.webtoon, "Page ${it + 1}") })

    @Test fun theStripStartsAtThePageWidthAndExportsTheChosenSliceHeight() {
        var exported: Pair<Int, Int>? = null
        compose.setContent { WebtoonExportDialog(webtoon, UiLanguage.ENGLISH, {}) { options -> exported = options.width to options.divideHeight } }
        compose.onNodeWithText("800").assertExists()
        compose.onNodeWithText("1280").performTextReplacement("1600")
        compose.onNodeWithText("Export").performClick()
        compose.waitForIdle()
        assertEquals(800 to 1600, exported)
    }

    @Test fun aSliceTooShortCannotExport() {
        compose.setContent { WebtoonExportDialog(webtoon, UiLanguage.ENGLISH, {}) { } }
        compose.onNodeWithText("1280").performTextReplacement("20")
        compose.onNodeWithText("Export").assertIsNotEnabled()
    }
}
