package app.inkloom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.inkloom.document.InkDocument
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.TimelapseDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The timelapse dialog turns recording on, exports a chosen length and deletes the recording. */
class TimelapseDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test fun recordingTurnsOnAndNothingExportsBeforeAFrameIsTaken() {
        var document by mutableStateOf(InkDocument(title = "Sketch"))
        compose.setContent { TimelapseDialog(document, 0, UiLanguage.ENGLISH, { document = document.copy(timelapse = it) }, {}, {}, {}) }
        compose.onNodeWithText("Export MP4").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Delete recording").assertIsNotEnabled()
        compose.onNode(isToggleable()).performClick()
        compose.waitForIdle()
        assertTrue(document.timelapse)
    }

    @Test fun theChosenLengthIsExportedAndTheRecordingCanBeDeleted() {
        val exported = mutableListOf<Int?>()
        var deleted = false
        compose.setContent { TimelapseDialog(InkDocument(title = "Sketch", timelapse = true), 120, UiLanguage.ENGLISH, {}, { exported += it.seconds }, { deleted = true }, {}) }
        compose.onNodeWithText("120").assertExists()
        compose.onNodeWithText("Export MP4").assertIsEnabled().performClick()
        compose.onNodeWithText("15 s").performClick()
        compose.onNodeWithText("Export MP4").performClick()
        compose.onNodeWithContentDescription("Delete recording").performClick()
        compose.waitForIdle()
        assertEquals(listOf(null, 15), exported)
        assertTrue(deleted)
    }
}
