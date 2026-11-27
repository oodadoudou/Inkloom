package app.inkloom

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushStudioCategoryStore
import app.inkloom.settings.BrushStudioPadStore
import app.inkloom.settings.PreferenceBrushPropertyPinStore
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.BrushStudioActions
import app.inkloom.ui.BrushStudioPanel
import app.inkloom.ui.BrushStudioSize
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** WP8a and WP8b: eyes, opening category, header, the one size, typing in place, and saving as it goes. */
class BrushStudioQuickFixesTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val pencil = requireNotNull(SystemBrushCatalog.byId("system-hb-pencil"))
    private val preset = BrushPresetV5Import.requirePreset(pencil)
    private val settings = AppSettings(language = UiLanguage.ENGLISH)

    @Before @After fun clean() {
        PreferenceBrushPropertyPinStore.of(context).clear()
        context.getSharedPreferences(BrushStudioCategoryStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(BrushStudioPadStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun anEyeChangesToolSettingsAtOnce() {
        show { Column { ToolSettingsPins(); Studio() } }
        compose.onNodeWithText("Brush Studio").assertDoesNotExist()
        compose.onNodeWithText(preset.identity.name).assertExists()
        compose.onNode(hasText("Properties") and isSelected()).assertExists()
        compose.onNodeWithContentDescription("pinned flow").assertExists()
        compose.onNodeWithContentDescription("Flow in Tool Settings").assertIsOn().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("pinned flow").assertDoesNotExist()
        compose.onNodeWithContentDescription("Flow in Tool Settings").assertIsOff().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("pinned flow").assertExists()
        compose.onNodeWithContentDescription("Opacity in Tool Settings").assertDoesNotExist()
        category("Stabilization")
        compose.onNodeWithContentDescription("Motion filtering in Tool Settings").assertIsOff().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("pinned motionFiltering").assertExists()
    }

    @Test fun reopensOnTheCategoryLastUsedForTheBrush() {
        var generation by mutableIntStateOf(0)
        show { key(generation) { Studio() } }
        compose.onNode(hasText("Properties") and isSelected()).assertExists()
        category("Pressure")
        compose.runOnUiThread { generation++ }
        compose.waitForIdle()
        compose.onNode(hasText("Pressure") and isSelected()).assertExists()
        listOf("Linear", "Soft", "Hard").forEach { compose.onAllNodesWithContentDescription(it)[0].assertExists() }
    }

    @Test fun valuesAreTypedInPlaceAndSavedOnce() {
        val saved = mutableListOf<BrushPresetV5>()
        show { Studio(onEdit = { saved += it }) }
        compose.onNodeWithContentDescription("Flow").performClick()
        compose.onNodeWithContentDescription("Flow input").performTextReplacement("30")
        compose.onNodeWithContentDescription("Flow input").performImeAction()
        compose.waitForIdle()
        assertTrue("The Studio is a palette and typing opens no dialog", compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("30%").assertExists()
        assertEquals("A typed value saves the brush once", 1, saved.size)
        assertEquals(.3f, saved.single().deposition.flow, .001f)
    }

    @Test fun aGestureSavesTheBrushWhenItEndsWithNoDone() {
        val saved = mutableListOf<BrushPresetV5>()
        show { Studio(onEdit = { saved += it }) }
        compose.onNodeWithContentDescription("Done").assertDoesNotExist()
        compose.onNodeWithContentDescription("Cancel").assertDoesNotExist()
        compose.onNodeWithContentDescription("Flow").performSemanticsAction(SemanticsActions.SetProgress) { it(.6f) }
        compose.waitForIdle()
        assertEquals(1, saved.size)
        assertEquals(.6f, saved.single().deposition.flow, .001f)
        // The same value again changes nothing, so it saves nothing.
        compose.onNodeWithContentDescription("Flow").performSemanticsAction(SemanticsActions.SetProgress) { it(.6f) }
        compose.waitForIdle()
        assertEquals(1, saved.size)
        category("Stabilization")
        compose.onNodeWithContentDescription("Motion filtering").performSemanticsAction(SemanticsActions.SetProgress) { it(.5f) }
        compose.waitForIdle()
        assertEquals("Each finished gesture is one save", 2, saved.size)
        assertEquals(.5f, saved.last().stroke!!.motionFiltering.amount, .001f)
        assertEquals("The second save keeps the first", .6f, saved.last().deposition.flow, .001f)
    }

    @Test fun theDrawingPadIsASwitch() {
        context.getSharedPreferences(BrushStudioPadStore.FILE, Context.MODE_PRIVATE).edit().putBoolean("shown", false).commit()
        show { Studio() }
        compose.onNodeWithContentDescription("Drawing pad settings").assertDoesNotExist()
        compose.onNodeWithContentDescription("Drawing pad").assertIsOff().performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Drawing pad settings").assertExists()
        compose.onNodeWithContentDescription("Brush test canvas").assertExists()
        assertTrue(BrushStudioPadStore.of(context).shown())
    }

    @Test fun theStudioSizeIsTheCanvasSize() {
        var canvas = 12f
        show { Studio(canvasSize = BrushStudioSize(canvas, pixels = false) { canvas = it }) }
        assertEquals(1, compose.onAllNodesWithContentDescription("Size").fetchSemanticsNodes().size)
        compose.onNodeWithText("12 px").assertExists()
        compose.onNodeWithContentDescription("Size").performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        compose.waitForIdle()
        assertEquals(40f, canvas, .001f)
        compose.onNodeWithText("40 px").assertExists()
    }

    @Test fun withoutACanvasSizeThePresetSizeStaysHidden() {
        show { Studio() }
        assertTrue(compose.onAllNodesWithContentDescription("Size").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithContentDescription("Opacity").assertExists()
    }

    /** The palette at its default floating size, wide enough to list its categories. */
    @Composable
    private fun Studio(onEdit: (BrushPresetV5) -> Unit = {}, canvasSize: BrushStudioSize? = null) =
        BrushStudioPanel(pencil, settings, onEdit, BrushStudioActions(onReset = {}, onDuplicate = {}),
            Modifier.size(520.dp, 620.dp), canvasSize)

    private fun category(name: String) {
        compose.onNodeWithContentDescription("Brush categories").performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.waitForIdle()
    }

    private fun show(content: @Composable () -> Unit) {
        compose.runOnUiThread { compose.activity.setContent { MaterialTheme { content() } } }
        compose.waitForIdle()
    }

    /** What a Tool Settings panel shows for the brush: the shared store's pins, refreshed on change. */
    @Composable
    private fun ToolSettingsPins() {
        val store = remember { PreferenceBrushPropertyPinStore.of(context) }
        var revision by remember { mutableIntStateOf(0) }
        LaunchedEffect(store) { store.changes.collect { revision++ } }
        val pinned = remember(revision) { store.pinned(pencil, preset) }
        Column { pinned.forEach { id -> Text(id, Modifier.semantics { contentDescription = "pinned $id" }) } }
    }
}
