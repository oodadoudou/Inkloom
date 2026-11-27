package app.inkloom

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** A finger held on the canvas opens the radial quick palette: slide and lift to pick, or lift and tap. */
class QuickPaletteWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val fixture = TestRule { base, description -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).putBoolean("showPageRail", false)
                .putBoolean("fingerDrawing", false)
                .putBoolean("touchHoldPalette", !description.methodName.contains("Eyedropper")).commit()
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

    /** The page's middle, in screen pixels. */
    private fun pageCentre(): Offset {
        val root = compose.onRoot().fetchSemanticsNode()
        return root.positionOnScreen + Offset(root.size.width / 2f, root.size.height * .45f)
    }

    private fun dp(value: Float) = value * compose.activity.resources.displayMetrics.density

    /** Runs a shell command as the system input would, and waits for it to finish. */
    private fun shell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { descriptor ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
    }

    /** One finger, injected through the system: down at [from], held [holdMillis], moved to [to], lifted. */
    private fun hold(from: Offset, to: Offset = from, holdMillis: Long = 900) {
        fun at(point: Offset) = "${point.x.toInt()} ${point.y.toInt()}"
        shell("input touchscreen motionevent DOWN ${at(from)}")
        SystemClock.sleep(holdMillis)
        if (to != from) (1..6).forEach { step -> shell("input touchscreen motionevent MOVE ${at(from + (to - from) * (step / 6f))}") }
        shell("input touchscreen motionevent UP ${at(to)}")
        SystemClock.sleep(200)
        compose.waitForIdle()
    }

    @Test fun slidingOntoASliceAndLiftingPicksIt() {
        openNotebook()
        compose.onNodeWithContentDescription("Close layers panel").assertDoesNotExist()
        val centre = pageCentre()
        // Layers is the slice down and to the right.
        hold(centre, centre + Offset(dp(54f), dp(54f)))
        compose.onNodeWithContentDescription("Close quick palette").assertDoesNotExist()
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Close layers panel").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun liftingInTheMiddleLeavesItOpenForATap() {
        openNotebook()
        hold(pageCentre())
        compose.onNodeWithContentDescription("Close quick palette").assertExists()
        // The palette's Eraser slice; the rail has an Eraser button of its own.
        val slice = androidx.compose.ui.test.hasContentDescription("Eraser") and !androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("tool-dock"))
        compose.onNode(slice).performClick()
        compose.onNodeWithContentDescription("Close quick palette").assertDoesNotExist()
        compose.waitForIdle()
        // The eraser is now the tool, so the palette offers the brush back in its place.
        hold(pageCentre())
        compose.onNodeWithContentDescription("Close quick palette").assertExists()
        compose.onNode(slice).assertDoesNotExist()
        compose.onNodeWithContentDescription("Close quick palette").performClick()
        compose.onNodeWithContentDescription("Close quick palette").assertDoesNotExist()
    }

    @Test fun theEyedropperSettingKeepsProcreatesHold() {
        openNotebook()
        hold(pageCentre())
        compose.onNodeWithContentDescription("Close quick palette").assertDoesNotExist()
    }
}
