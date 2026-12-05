package app.inkloom.ui

import app.inkloom.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class HelpPagesTest {
    @Test fun whatsNewShowsOnlyThisVersionsSection() {
        val notes = "# What's new\n## 1.1.0\n- later\n## 1.0.0\n- first\n"
        assertEquals("## 1.0.0\n- first", HelpPages.notesFor(notes, "1.0.0-debug"))
    }

    @Test fun theBundledNotesCoverTheBuiltVersion() {
        listOf("en", "zh").forEach { language ->
            val notes = File("src/main/assets/help/whats-new.$language.md").readText()
            assertNotNull("whats-new.$language.md has no ${BuildConfig.VERSION_NAME} section", HelpPages.notesFor(notes, BuildConfig.VERSION_NAME))
        }
    }
}
