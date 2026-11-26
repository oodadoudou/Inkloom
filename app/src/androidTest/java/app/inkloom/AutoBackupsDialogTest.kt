package app.inkloom

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.inkloom.document.AutoBackupEntry
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.AutoBackupsDialog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The automatic backup list restores or deletes one backup at a time, and says when there are none. */
class AutoBackupsDialogTest {
    @get:Rule val compose = createComposeRule()

    private val entries = listOf(
        AutoBackupEntry("a", "Story", 2_000_000_000_000L, File("/backups/a/2000000000000.zip")),
        AutoBackupEntry("b", "Sketch", 1_900_000_000_000L, File("/backups/b/1900000000000.zip")),
    )

    @Test fun eachBackupRestoresOrDeletesOnItsOwn() {
        val restored = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        compose.setContent { AutoBackupsDialog(entries, UiLanguage.ENGLISH, { restored += it.documentId }, { deleted += it.documentId }, {}) }
        compose.onNodeWithText("Story").assertExists()
        compose.onNodeWithText("Sketch").assertExists()
        compose.onAllNodesWithContentDescription("Restore Sketch", substring = true)[0].performClick()
        compose.onAllNodesWithContentDescription("Delete backup of Story", substring = true)[0].performClick()
        compose.waitForIdle()
        assertEquals(listOf("b"), restored)
        assertEquals(listOf("a"), deleted)
    }

    @Test fun anEmptyListSaysSo() {
        compose.setContent { AutoBackupsDialog(emptyList(), UiLanguage.ENGLISH, {}, {}, {}) }
        compose.onNodeWithText("No backups yet").assertExists()
    }
}
