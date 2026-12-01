package app.inkloom

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import app.inkloom.document.EpubExportOptions
import app.inkloom.document.ExportColorMode
import app.inkloom.document.InkDocument
import app.inkloom.document.InkPage
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.PdfExportOptions
import app.inkloom.document.RasterFileFormat
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.EpubExportDialog
import app.inkloom.ui.PageBatchExportDialog
import app.inkloom.ui.PdfExportDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** EPUB, PDF and page batch dialogs hand over their metadata, colour, tone and depth choices. */
class ExportOptionsDialogTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun epubDialogSendsTitleAuthorKindleAndColour() {
        var exported: EpubExportOptions? = null
        val document = InkDocument(title = "Notes", pages = listOf(InkPage(), InkPage(width = 3200f, spread = true)))
        compose.runOnUiThread {
            compose.activity.setContent { MaterialTheme { EpubExportDialog(document, UiLanguage.ENGLISH, {}, { exported = it }) } }
        }
        compose.onNodeWithText("Notes").performTextReplacement("My Manga")
        compose.onNodeWithText("Kindle").performClick()
        compose.onNodeWithText("Grayscale").performClick()
        compose.onNodeWithText("Export").performClick()
        val options = requireNotNull(exported)
        assertEquals("My Manga", options.title); assertTrue(options.kindle)
        assertEquals(ExportColorMode.GRAYSCALE, options.colorMode); assertEquals(RasterFileFormat.JPEG, options.format)
        assertTrue(options.splitSpreads)
    }

    @Test fun pdfDialogOffersMonochromeWithTone() {
        var exported: PdfExportOptions? = null
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme { PdfExportDialog(UiLanguage.ENGLISH, {}, onExport = { exported = it }) } } }
        compose.onNodeWithText("Monochrome").performClick()
        compose.onNodeWithContentDescription("Tone").performClick()
        compose.onNodeWithText("85 lpi").performClick()
        compose.onNodeWithText("Export").performClick()
        assertEquals(ExportColorMode.MONOCHROME, exported?.colorMode); assertEquals(85, exported?.monochrome?.toneLines)
    }

    @Test fun batchDialogWritesSixteenBitPsb() {
        var exported: PageRasterExportOptions? = null
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme { PageBatchExportDialog(UiLanguage.ENGLISH, {}, onExport = { exported = it }) } } }
        compose.onNodeWithContentDescription("Format").performClick()
        compose.onNodeWithText("PSB").performClick()
        compose.onNodeWithText("16-bit").performClick()
        compose.onNodeWithText("Export").performClick()
        assertEquals(RasterFileFormat.PSB, exported?.format); assertTrue(exported!!.deepColor)
    }
}
