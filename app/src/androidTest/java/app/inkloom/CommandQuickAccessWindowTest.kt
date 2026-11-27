package app.inkloom

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** The quick palette shows the commands chosen in Settings, and auto actions open from the Actions menu. */
class CommandQuickAccessWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val fixture = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).putBoolean("showPageRail", false)
                .putBoolean("fingerDrawing", false).putBoolean("touchHoldPalette", true)
                .putString("quickPaletteCommands", "UNDO|layer.clear||||||")
                .putString("autoActions", """[{"id":"a","name":"Inks","steps":["NEW_LAYER"]}]""").commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    private fun openNotebook() {
        compose.onNodeWithContentDescription("Notebook Distributed Systems. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1/3").fetchSemanticsNodes().isNotEmpty() }
        SystemClock.sleep(500)
    }

    private fun holdOnPage() {
        val root = compose.onRoot().fetchSemanticsNode()
        val centre = root.positionOnScreen + Offset(root.size.width / 2f, root.size.height * .45f)
        fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
        shell("input touchscreen motionevent DOWN ${centre.x.toInt()} ${centre.y.toInt()}")
        SystemClock.sleep(900)
        shell("input touchscreen motionevent UP ${centre.x.toInt()} ${centre.y.toInt()}")
        SystemClock.sleep(200)
        compose.waitForIdle()
    }

    @Test fun thePaletteShowsOnlyTheChosenCommands() {
        openNotebook()
        holdOnPage()
        compose.onNodeWithContentDescription("Close quick palette").assertExists()
        // Palette slices carry a selected state; the top bar's Undo button does not, and the rail's tools are not slices.
        fun slices(name: String) = compose.onAllNodesWithContentDescription(name).filter(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .filter(!androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("tool-dock")))
        slices("Undo").assertCountEquals(1)
        slices("Clear layer").assertCountEquals(1)
        slices("Eraser").assertCountEquals(0)
    }

    @Test fun autoActionsOpenFromTheActionsMenu() {
        openNotebook()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Tools").performClick()
        compose.onNodeWithText("Auto actions…").performClick()
        compose.onNodeWithText("Inks").assertExists()
        compose.onNodeWithContentDescription("New auto action").performClick()
        compose.onNodeWithText("Auto action 2").assertExists()
        compose.onNodeWithContentDescription("Record").performClick()
        compose.onNodeWithContentDescription("Stop recording").assertExists()
        compose.onNodeWithContentDescription("Stop recording").performClick()
        compose.onNodeWithText("Inks").assertExists()
    }
}
